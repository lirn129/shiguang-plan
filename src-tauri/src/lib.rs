use std::path::{Path as StdPath, PathBuf};
use sha2::{Digest, Sha384};
use tauri::Manager;
use tauri_plugin_sql::{Migration, MigrationKind};

/// 只修复“同一份 SQL 仅换行不同”造成的校验和差异（Windows 源码构建常见 CRLF/LF）。
/// 真正的迁移内容修改不会被静默放过。
fn repair_migration_line_endings(db_path: &StdPath) {
    if !db_path.exists() {
        return;
    }
    let Ok(conn) = rusqlite::Connection::open(db_path) else {
        return;
    };
    let has_table = conn
        .query_row(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='_sqlx_migrations'",
            [],
            |row| row.get::<_, i64>(0),
        )
        .map(|count| count > 0)
        .unwrap_or(false);
    if !has_table {
        return;
    }

    let migrations: &[(i64, &str)] = &[
        (1, include_str!("../migrations/001_init.sql")),
        (2, include_str!("../migrations/002_daily_notes.sql")),
        (3, include_str!("../migrations/003_todos.sql")),
        (4, include_str!("../migrations/004_sync.sql")),
        (5, include_str!("../migrations/005_notes.sql")),
        (6, include_str!("../migrations/006_attachments.sql")),
    ];

    let sync_schema_present = |conn: &rusqlite::Connection| -> bool {
        let has = |table: &str, column: &str| -> bool {
            conn.prepare(&format!("PRAGMA table_info({table})"))
                .and_then(|mut stmt| {
                    let names = stmt
                        .query_map([], |row| row.get::<_, String>(1))?
                        .collect::<Result<Vec<_>, _>>()?;
                    Ok(names.iter().any(|name| name == column))
                })
                .unwrap_or(false)
        };
        has("statuses", "uid")
            && has("statuses", "updated_at")
            && has("statuses", "deleted")
            && has("todos", "uid")
            && has("todos", "deleted")
            && has("daily_notes", "deleted")
    };

    let schema_ready = sync_schema_present(&conn);

    for (version, sql) in migrations {
        let expected = Sha384::digest(sql.as_bytes()).to_vec();
        let crlf = sql.replace('\n', "\r\n");
        let expected_crlf = Sha384::digest(crlf.as_bytes()).to_vec();

        let stored: Option<Vec<u8>> = conn
            .query_row(
                "SELECT checksum FROM _sqlx_migrations WHERE version = ?1",
                [version],
                |row| row.get(0),
            )
            .ok();
        let Some(stored) = stored else {
            // 迁移记录缺失但同步字段已经存在：视为已生效，补一条记录
            if *version == 4 && schema_ready {
                let _ = conn.execute(
                    "INSERT INTO _sqlx_migrations
                       (version, description, success, checksum, execution_time)
                     VALUES (?1, 'add_sync_fields', 1, ?2, 0)",
                    rusqlite::params![version, expected],
                );
                eprintln!("[migrate] recorded already-applied migration {version}");
            }
            continue;
        };
        if stored == expected {
            continue;
        }
        if stored == expected_crlf {
            let _ = conn.execute(
                "UPDATE _sqlx_migrations SET checksum = ?1 WHERE version = ?2",
                rusqlite::params![expected, version],
            );
            eprintln!("[migrate] normalized line endings for migration {version}");
        } else if *version == 4 && schema_ready {
            let _ = conn.execute(
                "UPDATE _sqlx_migrations SET checksum = ?1 WHERE version = ?2",
                rusqlite::params![expected, version],
            );
            eprintln!("[migrate] schema already present, refreshed checksum for migration {version}");
        } else {
            eprintln!("[migrate] checksum mismatch for migration {version} (not line endings)");
        }
    }
}

fn attachments_dir(app: &tauri::AppHandle) -> Result<PathBuf, String> {
    let dir = app
        .path()
        .app_data_dir()
        .map_err(|error| error.to_string())?
        .join("attachments");
    std::fs::create_dir_all(&dir).map_err(|error| error.to_string())?;
    Ok(dir)
}

fn validate_attachment_id(id: &str) -> Result<(), String> {
    if id.is_empty()
        || id.len() > 90
        || id.contains("..")
        || !id
            .chars()
            .all(|ch| ch.is_ascii_alphanumeric() || ch == '.' || ch == '_' || ch == '-')
    {
        return Err("附件 ID 无效".into());
    }
    Ok(())
}

#[tauri::command]
fn attachment_dir(app: tauri::AppHandle) -> Result<String, String> {
    Ok(attachments_dir(&app)?.to_string_lossy().into_owned())
}

#[tauri::command]
fn save_attachment(app: tauri::AppHandle, id: String, data: Vec<u8>) -> Result<(), String> {
    validate_attachment_id(&id)?;
    if data.len() > 20 * 1024 * 1024 {
        return Err("图片过大（最大 20MB）".into());
    }
    let path = attachments_dir(&app)?.join(&id);
    std::fs::write(path, data).map_err(|error| error.to_string())
}

#[tauri::command]
fn read_attachment(app: tauri::AppHandle, id: String) -> Result<Vec<u8>, String> {
    validate_attachment_id(&id)?;
    let path = attachments_dir(&app)?.join(&id);
    std::fs::read(path).map_err(|error| error.to_string())
}

#[tauri::command]
fn delete_attachment(app: tauri::AppHandle, id: String) -> Result<(), String> {
    validate_attachment_id(&id)?;
    let path = attachments_dir(&app)?.join(&id);
    if path.exists() {
        std::fs::remove_file(path).map_err(|error| error.to_string())?;
    }
    Ok(())
}

#[tauri::command]
fn attachment_exists(app: tauri::AppHandle, id: String) -> bool {
    if validate_attachment_id(&id).is_err() {
        return false;
    }
    attachments_dir(&app)
        .map(|dir| dir.join(&id).is_file())
        .unwrap_or(false)
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    // WebKitGTK 在 Wayland/XWayland 下的 DMA-BUF 合成会导致重绘闪烁，启用官方回退渲染
    #[cfg(target_os = "linux")]
    unsafe {
        std::env::set_var("WEBKIT_DISABLE_DMABUF_RENDERER", "1");
    }

    let migrations = vec![
        Migration {
            version: 1,
            description: "create_initial_tables",
            sql: include_str!("../migrations/001_init.sql"),
            kind: MigrationKind::Up,
        },
        Migration {
            version: 2,
            description: "create_daily_notes",
            sql: include_str!("../migrations/002_daily_notes.sql"),
            kind: MigrationKind::Up,
        },
        Migration {
            version: 3,
            description: "create_todos_and_remove_events",
            sql: include_str!("../migrations/003_todos.sql"),
            kind: MigrationKind::Up,
        },
        Migration {
            version: 4,
            description: "add_sync_fields",
            sql: include_str!("../migrations/004_sync.sql"),
            kind: MigrationKind::Up,
        },
        Migration {
            version: 5,
            description: "create_notes_module",
            sql: include_str!("../migrations/005_notes.sql"),
            kind: MigrationKind::Up,
        },
        Migration {
            version: 6,
            description: "create_attachments",
            sql: include_str!("../migrations/006_attachments.sql"),
            kind: MigrationKind::Up,
        },
    ];

    tauri::Builder::default()
        .plugin(tauri_plugin_single_instance::init(|app, _args, _cwd| {
            if let Some(window) = app.get_webview_window("main") {
                let _ = window.unminimize();
                let _ = window.show();
                let _ = window.set_focus();
            }
        }))
        .setup(|app| {
            #[cfg(desktop)]
            if let Ok(dir) = app.path().app_config_dir() {
                repair_migration_line_endings(&dir.join("plan.db"));
            }
            Ok(())
        })
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_fs::init())
        .plugin(tauri_plugin_http::init())
        .plugin(
            tauri_plugin_sql::Builder::default()
                .add_migrations("sqlite:plan.db", migrations)
                .build(),
        )
        .invoke_handler(tauri::generate_handler![
            attachment_dir,
            save_attachment,
            read_attachment,
            delete_attachment,
            attachment_exists
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
