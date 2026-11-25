# SPD Maker Desktop Launcher

Tauri v2 + React. The launcher stores data in `~/.spd-maker` (override with `SPD_MAKER_HOME`). Its vanilla instances run the official multiplatform Java JAR with a separate native save home; modded instances use the local, audited **v4.0.2** loader distribution and separate `saves`, `config`, `mods` and logs. Set `SPD_MAKER_REPO` to the trusted checkout if running a binary outside the checkout that built it.

## Build and verify

From the repository root with Node 18, stable Rust 1.94 and a full JDK 17/21 for Gradle:

```sh
./gradlew :loader-pc:installDist :example-mods:pc-demo:jar :example-mods:api-demo:jar
cargo +stable test --locked --manifest-path launcher-pc/src-tauri/Cargo.toml
cd launcher-pc
npm ci
npm run build
npm run tauri -- dev
```

The Rust core test command does not require desktop libraries. Tauri's desktop command requires platform WebView development libraries; on Linux provide GTK3 and WebKitGTK 4.1 via `pkg-config`. For an existing user-local sysroot where the `.pc` paths have been made relocatable, set `PKG_CONFIG_PATH`, `LIBRARY_PATH` and `LD_LIBRARY_PATH` for its pkg-config files and libraries. No global OS package installation is needed.

In the launcher:

1. Browse official releases, create two vanilla instances (different versions), Play, and verify console output and separate save homes. Close each game before changing its instance. For a managed-Java smoke check choose Temurin 17 or 21 and click **Install runtime** before Play. The GitHub asset and Adoptium runtime bytes are SHA-256 checked before use; releases without an upstream digest aren’t offered.
2. Create a modded 4.0.2 instance. Install trusted `example-mods/pc-demo/build/libs/pc-demo.jar`, run **Validate**, and Play. Disable the demo, clone the instance with a new ID, and verify the disabled state and save data are independent. Validation runs the actual Fabric dependency resolver and Mixin audit, including trusted `preLaunch` code; Lua and API dependencies are checked against their actual runtimes’ manifest rules. Fabric dependency errors also appear in the launch console.
3. Install `example-mods/lua-demo` as a folder and `example-mods/api-demo/build/libs/api-demo.jar`. Export PC `.spdpack`, then import it into an empty launcher home (`SPD_MAKER_HOME="$(mktemp -d)" npm run tauri -- dev`). Pack import keeps the source ID and won’t overwrite an existing instance. Packs carry only metadata and enabled mod payloads, not saves, config, logs, Java, or game files.
4. For Android export, start the launcher with `ANDROID_HOME` pointing at an existing SDK with Platform 36 and Build Tools 36.0.0, and Python 3 on `PATH`. Confirm export rejects an enabled Fabric mod; disable it and export again. Confirm the pack has Lua and a read-only D8 JAR, then import it in the Android launcher. You can inspect either pack with `python3 -m zipfile -l /absolute/path/to/demo.spdpack`.
5. For Lua push, enable remote debugging in **Mods → Development** on the receiving PC or Android game. Select a local installed Lua folder, enter the private IP (or use `adb forward tcp:8765 tcp:8765` and `127.0.0.1`), confirm the destination, and supply the remote debugger password. The package can be newly installed on the receiver. Use a trusted LAN only: the transfer is authenticated, **not encrypted**. The password is passed to the Python helper in its private child environment, not argv.

Install mods only from sources you trust. On PC, a mod folder, JAR, or individual resource in `mods/` can be a developer symlink. Cycles are rejected; installation, cloning, and pack export copy the target contents rather than preserving links. Hidden paths such as `.git` are skipped. Lua packages support up to 128 MiB of resources, 4,096 files, and 32 path levels, with up to 16 MiB per Lua source and 8 MiB per text resource.

Installed PC mods may opt into startup-only Java trampolines through `lua_hooks` without enabling Lua Dev mode. Android export supports compatible Lua and API mods, including a JAR with both Java API and Lua entrypoints. It does not include Fabric/Mixin mods or PC-only Lua hooks.
