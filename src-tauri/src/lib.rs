use std::path::Path as StdPath;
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
    ];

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
        let Some(stored) = stored else { continue };
        if stored == expected {
            continue;
        }
        if stored == expected_crlf {
            let _ = conn.execute(
                "UPDATE _sqlx_migrations SET checksum = ?1 WHERE version = ?2",
                rusqlite::params![expected, version],
            );
            eprintln!("[migrate] normalized line endings for migration {version}");
        } else {
            eprintln!("[migrate] checksum mismatch for migration {version} (not line endings)");
        }
    }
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
    ];

    tauri::Builder::default()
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
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
