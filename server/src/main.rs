use std::{
    collections::HashMap,
    net::SocketAddr,
    path::{Path, PathBuf},
    sync::Arc,
    time::{SystemTime, UNIX_EPOCH},
};

use argon2::{
    password_hash::{rand_core::OsRng, PasswordHash, PasswordHasher, PasswordVerifier, SaltString},
    Argon2,
};
use axum::{
    body::{Body, Bytes},
    extract::{DefaultBodyLimit, Path as AxumPath, State},
    http::{header, HeaderMap, HeaderValue, StatusCode},
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use jsonwebtoken::{decode, encode, DecodingKey, EncodingKey, Header, Validation};
use rusqlite::{params, Connection, OptionalExtension};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use tower_http::cors::{Any, CorsLayer};

struct AppState {
    db: std::sync::Mutex<Connection>,
    secret: String,
    limiter: RateLimiter,
    allow_register: bool,
}

struct RateLimiter {
    inner: std::sync::Mutex<HashMap<String, (i64, u32)>>,
}

impl RateLimiter {
    fn new() -> Self {
        Self { inner: std::sync::Mutex::new(HashMap::new()) }
    }

    fn allow(&self, key: &str, limit: u32, window_secs: i64) -> bool {
        let now = now_ts();
        let mut map = self.inner.lock().unwrap();
        if map.len() > 5000 {
            map.retain(|_, (start, _)| now - *start < 3600);
        }
        let entry = map.entry(key.to_string()).or_insert((now, 0));
        if now - entry.0 >= window_secs {
            *entry = (now, 0);
        }
        entry.1 += 1;
        entry.1 <= limit
    }
}

#[derive(Serialize, Deserialize)]
struct Claims {
    sub: i64,
    username: String,
    exp: usize,
}

#[derive(Deserialize)]
struct AuthInput {
    username: String,
    password: String,
}

#[derive(Deserialize)]
struct DataInput {
    #[serde(default)]
    base_revision: i64,
    data: Value,
}

fn now_ts() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs() as i64).unwrap_or(0)
}

fn err(status: StatusCode, message: &str) -> Response {
    (status, Json(json!({ "error": message }))).into_response()
}

fn validate(username: &str, password: &str) -> Result<(), Response> {
    let name = username.trim();
    if name.len() < 3 || name.len() > 32 {
        return Err(err(StatusCode::BAD_REQUEST, "用户名长度需要在 3–32 个字符之间"));
    }
    if !name.chars().all(|c| c.is_alphanumeric() || c == '_' || c == '-') {
        return Err(err(StatusCode::BAD_REQUEST, "用户名只能包含字母、数字、下划线和短横线"));
    }
    if password.len() < 6 {
        return Err(err(StatusCode::BAD_REQUEST, "密码至少 6 位"));
    }
    Ok(())
}

fn hash_password(password: &str) -> Result<String, Response> {
    let salt = SaltString::generate(&mut OsRng);
    Argon2::default()
        .hash_password(password.as_bytes(), &salt)
        .map(|h| h.to_string())
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "密码处理失败"))
}

fn verify_password(password: &str, hash: &str) -> bool {
    PasswordHash::new(hash)
        .map(|parsed| Argon2::default().verify_password(password.as_bytes(), &parsed).is_ok())
        .unwrap_or(false)
}

fn issue_token(state: &AppState, user_id: i64, username: &str) -> Result<String, Response> {
    let claims = Claims {
        sub: user_id,
        username: username.to_string(),
        exp: (now_ts() + 60 * 60 * 24 * 30) as usize,
    };
    encode(
        &Header::default(),
        &claims,
        &EncodingKey::from_secret(state.secret.as_bytes()),
    )
    .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "令牌生成失败"))
}

fn auth_user(state: &AppState, headers: &HeaderMap) -> Result<(i64, String), Response> {
    let raw = headers
        .get("authorization")
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
        .ok_or_else(|| err(StatusCode::UNAUTHORIZED, "缺少登录令牌"))?;
    let data = decode::<Claims>(
        raw,
        &DecodingKey::from_secret(state.secret.as_bytes()),
        &Validation::default(),
    )
    .map_err(|_| err(StatusCode::UNAUTHORIZED, "登录已过期，请重新登录"))?;
    Ok((data.claims.sub, data.claims.username))
}

async fn health() -> Json<Value> {
    Json(json!({ "ok": true, "service": "shiguang-server", "version": env!("CARGO_PKG_VERSION") }))
}

fn valid_attachment_id(id: &str) -> bool {
    if id.is_empty() || id.len() > 90 || id.contains("..") {
        return false;
    }
    let Some((base, ext)) = id.rsplit_once('.') else {
        return false;
    };
    if base.is_empty() || base.len() > 80 {
        return false;
    }
    let base_ok = base
        .chars()
        .all(|ch| ch.is_ascii_alphanumeric() || ch == '_' || ch == '-');
    let ext_ok = matches!(
        ext.to_ascii_lowercase().as_str(),
        "png" | "jpg" | "jpeg" | "gif" | "webp" | "bmp"
    );
    base_ok && ext_ok
}

fn attachment_mime(id: &str) -> &'static str {
    match id.rsplit_once('.').map(|(_, ext)| ext.to_ascii_lowercase()).as_deref() {
        Some("png") => "image/png",
        Some("jpg") | Some("jpeg") => "image/jpeg",
        Some("gif") => "image/gif",
        Some("webp") => "image/webp",
        Some("bmp") => "image/bmp",
        _ => "application/octet-stream",
    }
}

const MAX_ATTACHMENT_BYTES: usize = 12 * 1024 * 1024;

async fn put_attachment(
    State(state): State<Arc<AppState>>,
    AxumPath(uid): AxumPath<String>,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Json<Value>, Response> {
    let (user_id, _) = auth_user(&state, &headers)?;
    if !valid_attachment_id(&uid) {
        return Err(err(StatusCode::BAD_REQUEST, "附件 ID 无效"));
    }
    if body.is_empty() {
        return Err(err(StatusCode::BAD_REQUEST, "附件内容为空"));
    }
    if body.len() > MAX_ATTACHMENT_BYTES {
        return Err(err(StatusCode::PAYLOAD_TOO_LARGE, "附件过大（最大 12MB）"));
    }
    let mime = attachment_mime(&uid);
    let now = now_ts();
    let db = state.db.lock().unwrap();
    db.execute(
        "INSERT INTO attachments (user_id, uid, mime, size, data, updated_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6)
         ON CONFLICT(user_id, uid) DO UPDATE SET mime = excluded.mime,
           size = excluded.size, data = excluded.data, updated_at = excluded.updated_at",
        params![user_id, uid, mime, body.len() as i64, body.as_ref(), now],
    )
    .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    Ok(Json(json!({ "ok": true, "uid": uid, "mime": mime, "size": body.len() })))
}

async fn get_attachment(
    State(state): State<Arc<AppState>>,
    AxumPath(uid): AxumPath<String>,
    headers: HeaderMap,
) -> Result<Response, Response> {
    let (user_id, _) = auth_user(&state, &headers)?;
    if !valid_attachment_id(&uid) {
        return Err(err(StatusCode::BAD_REQUEST, "附件 ID 无效"));
    }
    let db = state.db.lock().unwrap();
    let row: Option<(String, i64, Vec<u8>)> = db
        .query_row(
            "SELECT mime, size, data FROM attachments WHERE user_id = ?1 AND uid = ?2",
            params![user_id, uid],
            |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
        )
        .optional()
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    let Some((mime, size, data)) = row else {
        return Err(err(StatusCode::NOT_FOUND, "附件不存在"));
    };
    let mut response = Response::new(Body::from(data));
    response.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_str(&mime).unwrap_or(HeaderValue::from_static("application/octet-stream")),
    );
    response.headers_mut().insert(
        header::CONTENT_LENGTH,
        HeaderValue::from_str(&size.to_string()).unwrap_or(HeaderValue::from_static("0")),
    );
    response.headers_mut().insert(
        header::CACHE_CONTROL,
        HeaderValue::from_static("private, max-age=31536000, immutable"),
    );
    Ok(response)
}

async fn delete_attachment(
    State(state): State<Arc<AppState>>,
    AxumPath(uid): AxumPath<String>,
    headers: HeaderMap,
) -> Result<Json<Value>, Response> {
    let (user_id, _) = auth_user(&state, &headers)?;
    if !valid_attachment_id(&uid) {
        return Err(err(StatusCode::BAD_REQUEST, "附件 ID 无效"));
    }
    let db = state.db.lock().unwrap();
    db.execute(
        "DELETE FROM attachments WHERE user_id = ?1 AND uid = ?2",
        params![user_id, uid],
    )
    .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    Ok(Json(json!({ "ok": true })))
}

async fn register(
    State(state): State<Arc<AppState>>,
    Json(input): Json<AuthInput>,
) -> Result<Json<Value>, Response> {
    if !state.allow_register {
        return Err(err(StatusCode::FORBIDDEN, "当前服务器已关闭注册"));
    }
    validate(&input.username, &input.password)?;
    let username = input.username.trim().to_string();
    if !state.limiter.allow(&format!("reg:{}", username.to_lowercase()), 5, 600) {
        return Err(err(StatusCode::TOO_MANY_REQUESTS, "注册过于频繁，请稍后再试"));
    }
    let hash = hash_password(&input.password)?;
    let db = state.db.lock().unwrap();
    let exists: Option<i64> = db
        .query_row("SELECT id FROM users WHERE username = ?1", params![username], |r| r.get(0))
        .optional()
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    if exists.is_some() {
        return Err(err(StatusCode::CONFLICT, "用户名已被占用"));
    }
    db.execute(
        "INSERT INTO users (username, password_hash, created_at) VALUES (?1, ?2, ?3)",
        params![username, hash, now_ts()],
    )
    .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    let user_id = db.last_insert_rowid();
    db.execute(
        "INSERT INTO user_data (user_id, revision, payload, updated_at) VALUES (?1, 0, ?2, ?3)",
        params![user_id, empty_snapshot().to_string(), now_ts()],
    )
    .ok();
    let token = issue_token(&state, user_id, &username)?;
    Ok(Json(json!({ "token": token, "username": username })))
}

async fn login(
    State(state): State<Arc<AppState>>,
    Json(input): Json<AuthInput>,
) -> Result<Json<Value>, Response> {
    let username = input.username.trim().to_string();
    if !state.limiter.allow(&format!("login:{}", username.to_lowercase()), 10, 300) {
        return Err(err(StatusCode::TOO_MANY_REQUESTS, "尝试次数过多，请稍后再试"));
    }
    let db = state.db.lock().unwrap();
    let row: Option<(i64, String)> = db
        .query_row(
            "SELECT id, password_hash FROM users WHERE username = ?1",
            params![username],
            |r| Ok((r.get(0)?, r.get(1)?)),
        )
        .optional()
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    let (user_id, hash) = row.ok_or_else(|| err(StatusCode::UNAUTHORIZED, "用户名或密码不正确"))?;
    if !verify_password(&input.password, &hash) {
        return Err(err(StatusCode::UNAUTHORIZED, "用户名或密码不正确"));
    }
    let token = issue_token(&state, user_id, &username)?;
    Ok(Json(json!({ "token": token, "username": username })))
}

async fn me(State(state): State<Arc<AppState>>, headers: HeaderMap) -> Result<Json<Value>, Response> {
    let (_, username) = auth_user(&state, &headers)?;
    Ok(Json(json!({ "username": username })))
}

async fn get_data(
    State(state): State<Arc<AppState>>,
    headers: HeaderMap,
) -> Result<Json<Value>, Response> {
    let (user_id, _) = auth_user(&state, &headers)?;
    let db = state.db.lock().unwrap();
    let row: Option<(i64, String)> = db
        .query_row(
            "SELECT revision, payload FROM user_data WHERE user_id = ?1",
            params![user_id],
            |r| Ok((r.get(0)?, r.get(1)?)),
        )
        .optional()
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    let (revision, payload) = row.unwrap_or((0, empty_snapshot().to_string()));
    let data: Value = serde_json::from_str(&payload).unwrap_or_else(|_| empty_snapshot());
    Ok(Json(json!({ "revision": revision, "data": data })))
}

async fn put_data(
    State(state): State<Arc<AppState>>,
    headers: HeaderMap,
    Json(input): Json<DataInput>,
) -> Result<Json<Value>, Response> {
    let (user_id, _) = auth_user(&state, &headers)?;
    let db = state.db.lock().unwrap();
    let row: Option<(i64, String)> = db
        .query_row(
            "SELECT revision, payload FROM user_data WHERE user_id = ?1",
            params![user_id],
            |r| Ok((r.get(0)?, r.get(1)?)),
        )
        .optional()
        .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    let (revision, payload) = row.unwrap_or((0, empty_snapshot().to_string()));
    if input.base_revision != revision {
        let data: Value = serde_json::from_str(&payload).unwrap_or_else(|_| empty_snapshot());
        return Err((
            StatusCode::CONFLICT,
            Json(json!({ "error": "数据已被其他设备更新", "revision": revision, "data": data })),
        )
            .into_response());
    }
    let next = revision + 1;
    db.execute(
        "INSERT INTO user_data (user_id, revision, payload, updated_at) VALUES (?1, ?2, ?3, ?4)
         ON CONFLICT(user_id) DO UPDATE SET revision = excluded.revision,
           payload = excluded.payload, updated_at = excluded.updated_at",
        params![user_id, next, input.data.to_string(), now_ts()],
    )
    .map_err(|_| err(StatusCode::INTERNAL_SERVER_ERROR, "数据库错误"))?;
    Ok(Json(json!({ "revision": next })))
}

fn empty_snapshot() -> Value {
    json!({
        "statuses": [],
        "todos": [],
        "noteCategories": [],
        "notes": [],
        "attachments": []
    })
}

fn load_secret(path: &Path) -> String {
    if let Ok(secret) = std::fs::read_to_string(path) {
        let trimmed = secret.trim().to_string();
        if trimmed.len() >= 16 {
            return trimmed;
        }
    }
    use rand::RngCore;
    let mut bytes = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut bytes);
    let secret: String = bytes.iter().map(|b| format!("{:02x}", b)).collect();
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let _ = std::fs::write(path, &secret);
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o600));
    }
    secret
}

fn init_db(path: &PathBuf) -> rusqlite::Result<Connection> {
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let conn = Connection::open(path)?;
    conn.execute_batch(
        "PRAGMA journal_mode=WAL;
         CREATE TABLE IF NOT EXISTS users (
           id INTEGER PRIMARY KEY AUTOINCREMENT,
           username TEXT NOT NULL UNIQUE,
           password_hash TEXT NOT NULL,
           created_at INTEGER NOT NULL
         );
         CREATE TABLE IF NOT EXISTS user_data (
           user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
           revision INTEGER NOT NULL DEFAULT 0,
           payload TEXT NOT NULL,
           updated_at INTEGER NOT NULL
         );
         CREATE TABLE IF NOT EXISTS attachments (
           user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
           uid TEXT NOT NULL,
           mime TEXT NOT NULL,
           size INTEGER NOT NULL,
           data BLOB NOT NULL,
           updated_at INTEGER NOT NULL,
           PRIMARY KEY (user_id, uid)
         );",
    )?;
    Ok(conn)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn attachment_ids_are_validated() {
        assert!(valid_attachment_id("abc123.webp"));
        assert!(valid_attachment_id("a_b-c.png"));
        assert!(valid_attachment_id("A.JPG"));
        assert!(!valid_attachment_id(""));
        assert!(!valid_attachment_id("../secret.png"));
        assert!(!valid_attachment_id("abc"));
        assert!(!valid_attachment_id("abc.svg"));
        assert!(!valid_attachment_id("abc.png.exe"));
        assert!(!valid_attachment_id("bad name.png"));
        assert!(!valid_attachment_id(".png"));
    }

    #[test]
    fn attachment_mime_matches_extension() {
        assert_eq!(attachment_mime("a.webp"), "image/webp");
        assert_eq!(attachment_mime("a.PNG"), "image/png");
        assert_eq!(attachment_mime("a.jpeg"), "image/jpeg");
        assert_eq!(attachment_mime("a.unknown"), "application/octet-stream");
    }

    #[test]
    fn empty_snapshot_has_current_shape() {
        let snapshot = empty_snapshot();
        assert!(snapshot["statuses"].as_array().unwrap().is_empty());
        assert!(snapshot["noteCategories"].as_array().is_some());
        assert!(snapshot["attachments"].as_array().is_some());
    }
}

#[tokio::main]
async fn main() {
    let bind: SocketAddr = std::env::var("SHIGUANG_BIND")
        .unwrap_or_else(|_| "0.0.0.0:8787".into())
        .parse()
        .expect("SHIGUANG_BIND 格式错误");
    let db_path = PathBuf::from(std::env::var("SHIGUANG_DB").unwrap_or_else(|_| "shiguang.db".into()));
    let secret_path = std::env::var("SHIGUANG_SECRET_FILE")
        .map(PathBuf::from)
        .unwrap_or_else(|_| {
            let mut p = db_path.clone();
            p.set_file_name("secret.key");
            p
        });
    let secret = std::env::var("SHIGUANG_SECRET").unwrap_or_else(|_| load_secret(&secret_path));
    let allow_register = std::env::var("SHIGUANG_ALLOW_REGISTER")
        .map(|value| !(value == "0" || value.eq_ignore_ascii_case("false")))
        .unwrap_or(true);
    let conn = init_db(&db_path).expect("无法打开数据库");
    let state = Arc::new(AppState {
        db: std::sync::Mutex::new(conn),
        secret,
        limiter: RateLimiter::new(),
        allow_register,
    });

    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_methods(Any)
        .allow_headers(Any);

    let app = Router::new()
        .route("/api/health", get(health))
        .route("/api/register", post(register))
        .route("/api/login", post(login))
        .route("/api/me", get(me))
        .route("/api/data", get(get_data).put(put_data))
        .route(
            "/api/attachments/{uid}",
            get(get_attachment)
                .put(put_attachment)
                .delete(delete_attachment)
                .layer(DefaultBodyLimit::max(MAX_ATTACHMENT_BYTES)),
        )
        .layer(DefaultBodyLimit::max(8 * 1024 * 1024))
        .layer(cors)
        .with_state(state);

    println!("时光计划同步服务已启动: http://{}", bind);
    println!("数据库: {}", db_path.display());
    println!("开放注册: {}", if allow_register { "是" } else { "否" });
    let listener = tokio::net::TcpListener::bind(bind).await.expect("端口监听失败");
    axum::serve(listener, app).await.expect("服务运行失败");
}
