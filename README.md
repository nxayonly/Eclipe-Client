# Eclipe Client — Eclipe Arcanum

Windows x64 desktop launcher for Minecraft Java Edition, built with Tauri 2, Rust, React and SQLite.

## Run or build on Windows

Use Windows 10 or 11, Node.js 22.12 or newer, stable x64 MSVC Rust, Microsoft C++ Build Tools with the Desktop development with C++ workload and a Windows SDK, and Microsoft Edge WebView2. The NSIS installer uses Tauri’s WebView2 bootstrapper. [Tauri Windows prerequisites](https://v2.tauri.app/start/prerequisites/) · [Windows installer documentation](https://v2.tauri.app/distribute/windows-installer/)

1. Run `setup.bat` to install npm dependencies from the lockfile.
2. Run `dev.bat` for the desktop development window.
3. Run `build.bat` for the Windows executable and NSIS installer.

The equivalent npm commands are `npm ci`, `npm run tauri dev`, and `npm run tauri build`. The default output is under `src-tauri/target/release/`. The build script also creates `EclipeClient.exe` at that location and `bundle/nsis/EclipeClient-Setup.exe`. The release executable uses the machine’s WebView2 installation.

The Windows setup defaults to `%APPDATA%\EclipeClient\app`. Profiles, instances and game downloads live under `%APPDATA%\EclipeClient`, alongside the `app` folder. The installer directory page and the NSIS `/D=` argument support an explicit installation path.

## Microsoft sign-in

Launcher maintainers can register a public desktop client for personal Microsoft accounts and configure `http://localhost` as the desktop loopback redirect URI. The bound loopback port is selected for each login. Submit the public application ID for Minecraft Services approval. [Microsoft registration guide](https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app) · [Minecraft Services review form](https://aka.ms/mce-reviewappid)

In an installed copy with Microsoft sign-in configured, **Sign in with Microsoft** opens Microsoft's account chooser in a separate Eclipe window. Launch a Minecraft instance with the saved Microsoft profile to play on Java Edition servers or Realms. [Minecraft Java Edition multiplayer guide](https://help.minecraft.net/hc/en-us/articles/32899741198989)

To ship an installer with sign-in already configured, set `ECLIPE_MICROSOFT_CLIENT_ID` in the project’s `.env` file using `.env.example` as a template, then run `build.bat`. The build embeds the public ID in the EXE and installer. A maintainer can also set it in the build shell.

```powershell
$env:ECLIPE_MICROSOFT_CLIENT_ID = '<approved-public-application-id>'
.\build.bat
```

The application also accepts the variable at runtime. The desktop PKCE flow uses the public application ID. Each player signs in with their own Microsoft account. [Microsoft native OAuth and PKCE](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow) · [Loopback redirect registration](https://learn.microsoft.com/en-us/entra/identity-platform/reply-url)

Microsoft tokens are kept in Windows Credential Manager. **Add offline account** creates a local username. **Play offline** starts an installed instance of Minecraft 1.17 or newer from its local files. An offline account uses the ownership check from a Microsoft account retained in Eclipe. A Microsoft profile can also play offline with its own saved player name and UUID. Both require ownership verified within 30 days and use Minecraft’s single-player mode with multiplayer and chat disabled. Microsoft login and cosmetic skin upload use the caller’s real account and will change their official skin when confirmed.

## Game content and instances

Versions come from Mojang’s current manifest. Runtime selection follows the version’s Java component and major version. The launcher uses Fabric and Quilt profiles, and runs Forge and NeoForge installer processors for supported packages. Older loaders and individual third-party packs can have additional requirements. [Minecraft manifest](https://minecraft.wiki/w/Version_manifest.json) · [Fabric Meta](https://github.com/FabricMC/fabric-meta) · [NeoForge versioning](https://github.com/neoforged/Documentation/blob/main/docs/gettingstarted/versioning.md)

Modrinth installation resolves required dependencies for the selected game and loader. Optional pack files are skipped on import. CurseForge imports that reference hosted files require the runtime environment variable `ECLIPE_CURSEFORGE_API_KEY` from an authorized CurseForge integration. If the provider marks a file as unavailable to third-party launchers, import reports that file. Locally uploaded content is subject to the mod’s or pack’s compatibility and licensing. Deploy installed data packs from the Content tab to an existing saved world. [Modrinth API](https://docs.modrinth.com/api/) · [Modrinth pack format](https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack)

The instance directory contains game saves, settings, local files and logs. The shared launcher folders under `%APPDATA%\EclipeClient` hold Java runtimes, Minecraft libraries, assets and the SQLite database. Instance backups include game data. Launcher backups carry instance data, local profiles, skin and wardrobe data, and basic theme settings. Restoring a launcher backup creates copies of imported instances and leaves Microsoft credentials in Windows Credential Manager. Keep exports private unless the included content licenses permit sharing.

## In-game Arcanum menu

Launch a **Minecraft 1.21.11 Fabric** instance with **Fabric Loader 0.17.3 or newer** from Eclipe Client to open the Arcanum title screen. Eclipe supplies the companion mod at launch and leaves third-party mods in the instance's `mods` directory. The **Mods** button opens Mod Menu when it is installed and otherwise opens Eclipe's searchable list of loaded mods. Multiplayer and Realms use Minecraft's normal account restrictions.

The title screen uses the selected profile's skin and player model. The preview shows the profile's official cape or a cape equipped in Arcanum Wardrobe. Drag the player to rotate it. **Eclipe Settings** controls animations, particles, mouse tracking, and the original eclipse backdrop. Equipment changes in the in-game **Cosmetics** screen apply to that instance's menu preview. **Use launcher setup** restores the launcher wardrobe selection as the source for that instance.

When Essential is enabled, the title screen's **Essential** button opens its native Quick Access menu for Host, Social, Wardrobe, Pictures, Settings, and Account. Essential's pause-screen layout and global notifications still follow its own settings.

The launcher bundles a remapped menu JAR in `src-tauri/resources`. To rebuild it after editing `game-menu/`, use a JDK supported by Gradle 9.2.1 (Java 21 works) and run the following commands from the project root. The launcher build uses the bundled JAR and does not require Java tooling when the menu source has not changed.

```powershell
.\game-menu\gradlew.bat -p game-menu build bundleLauncher
.\build.bat
```

## In-game Client Hub

Press **Right Shift** from gameplay to open the Eclipe Hub. **Modules** opens a three-column browser with favorites, search, keybinds, and individual settings. Very narrow windows use two columns. **Cosmetics** opens the in-game wardrobe. **HUD Editor** overlays the world and lets you move, resize, hide, and align enabled HUD elements. Escape returns to the previous screen. The Hub key closes Eclipe screens during play and can be rebound in **Modules → Client Settings** or Minecraft's key bindings.

The compact Hub's Modules card uses the supplied `hub-modules-banner.png` at its original aspect ratio. The eclipse glow and hover sweep follow the client animation setting. The counter on the banner reads the current module state. The module browser and individual settings screens share a distinct pixel icon for each module.

Open **Eclipe Settings → FPS Boost** from the title screen or **Modules → FPS Boost** in-game. **Balanced** caps gameplay at 120 FPS with up to 10 chunks of render distance. **Max FPS** runs uncapped with up to 6 chunks and lighter effects. **Low-spec** runs uncapped with up to 4 chunks, shorter entity distance, and reduced chunk effects. Low-spec temporarily pauses Eclipe's Motion Blur and Dynamic Lights. The presets turn VSync off and keep an already shorter render distance.

**Frame cap** cycles through 60 FPS, 120 FPS, and unlimited. In windowed mode, **Fit window to 540p** reduces the window size for the current session. **Restore window size** and **Restore previous video settings** undo their respective changes. The launcher pauses its 3D preview while Minecraft is running and the launcher is in the background.

For compatible Fabric 1.21.11 instances, **Content → Add Sodium** opens the existing Modrinth installer with Sodium preselected. The FPS Boost screen shows whether Minecraft is using Sodium.

Move HUD elements with the left mouse button, resize them with the wheel, and hide them with the right mouse button. Re-enable a hidden element in **Modules → HUD**. In **Keystrokes → Edit key layout**, add a keyboard or mouse input, select its tile to edit its label and dimensions, and drag it to place it. **Reset layout** restores the default keys. HUD positions use relative screen anchors and persist with the module settings in the instance's `config/eclipe-client/active.json`.

Use **Modules → Client Settings** to export a named JSON profile, load a saved profile, or import a file. The **Open profile folder** button opens the instance's `config/eclipe-client/profiles` directory. Wardrobe equipment uses the existing instance menu preferences and is previewed on the local player in third person. Use the wardrobe preview controls or drag and scroll the model to inspect it.

The rendering modules act on the local client. Hitbox Display uses Minecraft's debug hitboxes in singleplayer. Motion Blur blends world frames and yields to an active Iris shader pack. Entity Culling uses a bounded occlusion check, while the two FPS limiters adjust the client frame cap. Discord Rich Presence uses the Windows desktop client's local IPC connection and requires a Discord application ID in the module settings.

`scripts/generate-gameplay-art.py` regenerates the wardrobe item silhouettes and Shadow Mantle cape texture. `scripts/generate-module-icons.py` regenerates the module icon atlas. The launcher supplies the updated companion when starting a compatible Fabric instance.

## Signed updates

Open **Settings → About → Check for updates** to check the stable feed on [Eclipe Client GitHub Releases](https://github.com/nxayonly/Eclipe-Client/releases). Select **Update and restart** to download and verify the signed installer. On Windows, the launcher closes for installation and opens again when the update finishes.

Generate a Tauri signing key once with `npm run tauri signer generate -- -w <private-key-path>`. Keep the private key outside the project and use the same signing key for future releases. Set `TAURI_SIGNING_PRIVATE_KEY` to the private key path and `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` to its password through your release environment.

From a Windows build shell with the Visual Studio C++ tools and Java available, build a release with a higher version than the last one you shipped.

```powershell
.\scripts\build-release.ps1 -Version 1.0.3 -GitHubRepo nxayonly/Eclipe-Client -PublicKeyPath <public-key-file> -Notes "Release notes"
```

Upload the signed installer, its `.sig` file, and `latest.json` from `src-tauri/target/signed-releases/1.0.3` to the public GitHub release tagged `v1.0.3`. For another HTTPS host, use `-FeedUrl` and `-AssetBaseUrl` in place of `-GitHubRepo`. Upload the installer at the manifest's asset URL and publish `latest.json` last.

Distribute the first updater-enabled installer once. Earlier builds without a configured endpoint cannot discover it. The release script binds signatures to each version and enables passive Windows installation. [Tauri updater configuration and release feed format](https://v2.tauri.app/plugin/updater/)

Updater signing and Windows Authenticode are separate. Set the organization’s code-signing configuration in the release build for Windows distribution. [Tauri Windows code signing](https://v2.tauri.app/distribute/sign/windows/)

## Verification

```powershell
npm test
npm run build
cargo test --manifest-path src-tauri/Cargo.toml
cargo test --manifest-path src-tauri/Cargo.toml live_providers -- --ignored --nocapture
cargo test --manifest-path src-tauri/Cargo.toml live_install -- --ignored --nocapture
node tests/integration/desktop-smoke.mjs
```

The optional provider test queries Mojang, Fabric, Quilt, Forge, NeoForge, and Modrinth. The optional installation test downloads the game and Java to isolated temporary data. The desktop smoke test starts a built executable using WebView2 and an isolated temporary Windows data directory. Run it with `--verify-sign-in-window` after the executable path to check that the launcher opens and closes Microsoft's authorization page with a test ID. For a build with an embedded Microsoft ID, use `--microsoft-configured` to verify that its sign-in button is enabled. A real online launch requires a Minecraft license and an approved Microsoft registration. A signed-update installation requires your release key and feed.

## Art and licenses

The built-in icon, skins and cape textures are original. `scripts/artwork.py` regenerates their raster files using Pillow. The eclipse illustration in `public/backgrounds/eclipse.webp` was created using the built-in OpenAI image generation tool. The in-game Arcanum backdrop in `game-menu/src/main/resources/assets/eclipe_menu/textures/gui/eclipse.png` is a separate image generated from that illustration with a centered violet eclipse, a gothic castle on a floating island, a Nether portal, and reflective water. `scripts/generate-menu-art.py` regenerates the menu lettering, icons, glows, and lossless PNG copy of the original illustration.

> Create a full-resolution widescreen 16:9 background-only environment illustration for a Minecraft Java menu, editing the supplied Eclipe eclipse backdrop as the art reference. Keep its existing purple-black color palette, electric violet corona, dark jagged voxel terrain and layered mist. Recompose the glowing black eclipse near upper center (52% x, 28% y) and add in the center middle distance a small but detailed gothic voxel castle atop a floating island, a few secondary floating islands, and a small luminous purple Nether portal at the water's edge in the middle foreground. Reflect the purple glow in calm dark water along the bottom third. Keep the outer left and right thirds much darker and visually quiet for 3D player and menus, with atmosphere and landscape detail to the edges. The scene should feel cinematic, high fidelity and deeply violet, with clear Minecraft-like blocks in the castle and land forms. No text, no characters, no UI, no logo, no panels, no framing.

> Original widescreen 3:2 dark fantasy desktop Minecraft launcher hero environment background, no characters no blocks foreground and no text. Center-right a huge black lunar eclipse with a thin electric violet corona and radiant lilac rim lighting. Below misty jagged voxel-like rocky cliffs and black pine silhouettes, layered mountain valley, subtle purple ether and sparse stars. Cinematic video game environment concept art, high quality, near black plum / midnight purple and violet, controlled contrast. Fade to very dark black purple on left for UI copy. The eclipse is prominent upper right with quiet space below where a realtime avatar will be placed.

See [LICENSE](LICENSE) for source licensing. Minecraft is a trademark of Microsoft. Eclipe Client is an independent launcher.
