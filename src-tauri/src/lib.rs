use tauri_plugin_sql::{Migration, MigrationKind};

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
