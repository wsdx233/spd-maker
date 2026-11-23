fn main() {
    #[cfg(feature = "desktop")]
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(
        tauri_build::AppManifest::new().commands(&[
            "releases", "instances", "create_instance", "clone_instance", "mods",
            "install_mod", "toggle_mod", "validate_instance", "install_runtime", "play",
            "game_output", "export_pack", "import_pack", "push_lua", "pick_path",
        ]),
    )).expect("Failed to set up Tauri command permissions");
}
