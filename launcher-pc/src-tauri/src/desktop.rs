use crate::{downloads::{self, Release}, games::{self, Games, Output}, instances::{Instance, Mode, Store}, mods::{self, Mod}, packs::{self, Platform}};
use anyhow::{Context, Result, ensure};
use std::{path::PathBuf, sync::Mutex};
use tauri::{AppHandle, Manager, State, WindowEvent};
use tauri_plugin_dialog::DialogExt;
use zeroize::Zeroizing;

type Ipc<T> = std::result::Result<T, String>;

struct Backend { store: Store, repo: PathBuf, writes: Mutex<()>, games: Games }

fn error(err: anyhow::Error) -> String { format!("{err:#}") }

async fn work<T: Send + 'static>(f: impl FnOnce() -> Result<T> + Send + 'static) -> Ipc<T> {
    tauri::async_runtime::spawn_blocking(f).await.map_err(|_| "Launcher task interrupted".to_owned())?.map_err(error)
}

async fn write<T: Send + 'static>(app: AppHandle, f: impl FnOnce(&Backend) -> Result<T> + Send + 'static) -> Ipc<T> {
    work(move || {
        let backend = app.state::<Backend>();
        let _guard = backend.writes.lock().unwrap_or_else(|e| e.into_inner());
        f(&backend)
    }).await
}

#[tauri::command]
async fn releases(page: u32) -> Ipc<Vec<Release>> { work(move || downloads::releases(page)).await }

#[tauri::command]
async fn instances(app: AppHandle) -> Ipc<Vec<Instance>> { write(app, |b| b.store.list()).await }

#[tauri::command]
async fn create_instance(app: AppHandle, id: String, name: String, version: String, mode: Mode) -> Ipc<Instance> {
    write(app, move |b| b.store.create(Instance { id, name, version, mode })).await
}

#[tauri::command]
async fn clone_instance(app: AppHandle, id: String, new_id: String, name: String) -> Ipc<Instance> {
    write(app, move |b| { b.games.idle(&id)?; b.store.clone_instance(&id, new_id, name) }).await
}

#[tauri::command]
async fn mods(app: AppHandle, id: String) -> Ipc<Vec<Mod>> {
    write(app, move |b| mods::inventory(&b.store.get(&id)?.1)).await
}

#[tauri::command]
async fn install_mod(app: AppHandle, id: String, path: PathBuf, consent: bool) -> Ipc<()> {
    write(app, move |b| {
        ensure!(consent, "Only install mods from authors you trust; JVM mods run with your privileges");
        b.games.idle(&id)?;
        let (instance, root) = b.store.get(&id)?;
        ensure!(instance.mode == Mode::Modded, "Mods require a modded instance");
        mods::install(&root, &path)
    }).await
}

#[tauri::command]
async fn toggle_mod(app: AppHandle, id: String, name: String, enabled: bool) -> Ipc<()> {
    write(app, move |b| {
        b.games.idle(&id)?;
        let (instance, path) = b.store.get(&id)?;
        ensure!(instance.mode == Mode::Modded, "Mods require a modded instance");
        mods::toggle(&path, &name, enabled)
    }).await
}

#[tauri::command]
async fn install_runtime(app: AppHandle, java: String) -> Ipc<()> {
    write(app, move |b| {
        ensure!(matches!(java.as_str(), "17" | "21"), "Selectable Temurin runtimes are 17 and 21");
        downloads::java(&b.store.root, &java)?;
        Ok(())
    }).await
}

#[tauri::command]
async fn validate_instance(app: AppHandle, id: String, java: String) -> Ipc<()> {
    write(app, move |b| {
        b.games.idle(&id)?;
        let (instance, path) = b.store.get(&id)?;
        let vm = downloads::java(&b.store.root, &java)?;
        let jar = downloads::game(&b.store.root, &instance.version)?;
        games::validate(&b.repo, &instance, &path, &vm, &jar)
    }).await
}

#[tauri::command]
async fn play(app: AppHandle, id: String, java: String, lua_dev: bool) -> Ipc<()> {
    write(app, move |b| {
        b.games.idle(&id)?;
        let (instance, path) = b.store.get(&id)?;
        let items = mods::inventory(&path)?;
        ensure!(instance.mode == Mode::Modded || items.is_empty(), "Vanilla instances cannot load mods");
        let vm = downloads::java(&b.store.root, &java)?;
        let jar = downloads::game(&b.store.root, &instance.version)?;
        let cmd = games::command(&b.repo, &instance, &path, &vm, &jar, lua_dev, false)?;
        b.games.start(&instance, &path, cmd)
    }).await
}

#[tauri::command]
fn game_output(state: State<'_, Backend>, id: String, after: u64) -> Ipc<Output> { state.games.output(&id, after).map_err(error) }

#[tauri::command]
async fn export_pack(app: AppHandle, id: String, path: PathBuf, platform: Platform, java: String) -> Ipc<()> {
    write(app, move |b| {
        b.games.idle(&id)?;
        let (instance, home) = b.store.get(&id)?;
        packs::export(&b.store, &b.repo, instance, &home, &path, platform, &java)
    }).await
}

#[tauri::command]
async fn import_pack(app: AppHandle, path: PathBuf, consent: bool) -> Ipc<Instance> {
    write(app, move |b| packs::import(&b.store, &path, consent)).await
}

#[tauri::command]
async fn push_lua(app: AppHandle, id: String, name: String, address: String, port: u16, key: String, consent: bool) -> Ipc<()> {
    let key = Zeroizing::new(key);
    write(app, move |b| {
        let (instance, path) = b.store.get(&id)?;
        ensure!(instance.mode == Mode::Modded, "Lua push requires a modded instance");
        games::push(&b.repo, &path, &name, &address, port, key, consent)
    }).await
}

#[tauri::command]
async fn pick_path(app: AppHandle, kind: String) -> Ipc<Option<String>> {
    work(move || {
        let picker = app.dialog().file();
        let chosen = match kind.as_str() {
            "jar" => picker.add_filter("JVM mod", &["jar"]).blocking_pick_file(),
            "folder" => picker.blocking_pick_folder(),
            "import" => picker.add_filter("SPD pack", &["spdpack"]).blocking_pick_file(),
            "export" => picker.add_filter("SPD pack", &["spdpack"]).set_file_name("instance.spdpack").blocking_save_file(),
            _ => anyhow::bail!("Unknown picker kind"),
        };
        chosen.map(|chosen| {
            chosen.into_path().context("Choose a local filesystem path")?.into_os_string().into_string()
                .map_err(|_| anyhow::anyhow!("Selected path is not UTF-8"))
        }).transpose()
    }).await
}

pub fn run() {
    let startup = tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .setup(|app| {
            let root = match std::env::var_os("SPD_MAKER_HOME") {
                Some(path) => PathBuf::from(path),
                None => dirs::home_dir().context("Could not find the user's home directory")?.join(".spd-maker"),
            };
            let store = Store::open(root)?;
            app.manage(Backend { store, repo: games::repository()?, writes: Mutex::new(()), games: Games::default() });
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                if window.state::<Backend>().games.any_running() {
                    api.prevent_close();
                    window.dialog().message("Close the running game window before quitting the launcher.")
                        .title("SPD is running").show(|_| {});
                }
            }
        })
        .invoke_handler(tauri::generate_handler![releases, instances, create_instance, clone_instance, mods,
            install_mod, toggle_mod, validate_instance, install_runtime, play, game_output,
            export_pack, import_pack, push_lua, pick_path])
        .run(tauri::generate_context!());
    if let Err(err) = startup { eprintln!("Cannot run SPD Maker Launcher: {err}"); }
}
