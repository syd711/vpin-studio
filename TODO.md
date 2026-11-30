- make a deep review of the wiki documentation. make sure that no documentation is in the "documentation" folder of the Studio except screenshots. Rewrite articles if required. create new documenatation where it is feasable. Make sure the documenation feature of the mcp server has everything it needs. consider also the .md files you generated in the .claude fodler for the different analysis and their fixes. 

## Java runtime update (concept 2026-11-30)

Concept: https://claude.ai/artifact/3njrvECdPVi8FYeWys3F5K. All OSes: Windows full/client installs, Linux client + server,
macOS DMG x64 + arm64. Runtime source: Azul CDN URL (`cdn.azul.com/zulu/bin/…`), pinned with sha256/size; the Azul
Metadata API (`api.azul.com/metadata/v1/zulu/packages/`) is only used to bump the manifest. Target: Zulu 25.38.201 (Java 25.0.5.1).

### Defects (fix first)
- [ ] `zulu.jre.bundle.macosx64` in `vpin-studio-ui/pom.xml` points at the aarch64 tarball
- [ ] `update-server-linux.sh` restarts with `java -jar` from PATH → start via `VPin-Studio-Server-linux_x64.sh` (bundled JRE)
- [ ] Release attaches `java-runtime-win.zip`, which no job builds; `java-runtime-mac-<arch>.zip` is built but unused
- [ ] `resources/update-runtime.bat` downloads a no longer existing `java-runtime.zip` from main → remove from client installer
- [ ] Dead `Updater.JRE_*` constants + `JRE_VERSION_CHECK` (and the pom comment asking to keep them in sync)

### Manifest + build
- [ ] `runtime.json` in repo root: `distroVersion`, `minimumDistroVersion`, per platform (`windows-x64`, `linux-x64`, `macos-x64`, `macos-aarch64`) `url`, `sha256`, `size`; attach to every release
- [ ] Maven (`vpin-studio-ui` download/unzip, installers) and `workflow.yml` (via `jq`, verify with `sha256sum`) read the manifest instead of hardcoded names; filter it into `vpin-studio-commons` resources
- [ ] `bump-jre.yml` workflow: query the Azul Metadata API per platform, write `runtime.json`, open a PR
- [ ] Linux client/server: JRE in a stable `jre/` folder, launcher scripts use `./jre/bin/java` and migrate old `zulu*-linux_x64/` folders; drop legacy macOS script zip + `VPin-Studio-macosx_aarch64.sh`

### Detection + update
- [ ] `RuntimeInfo` (java.version, `IMPLEMENTOR_VERSION` from `<java.home>/release`, os/arch, `managed` = bundled + writable, pending swap); never touch unmanaged runtimes
- [ ] `RuntimeUpdater` in commons: load manifest of the target release (release asset, fallback classpath), download, verify sha256/size, extract to `*.new`, validate with `java -version`
- [ ] Swap in the update scripts after exit: `runtime → *.old`, `*.new → runtime`, rollback if the start fails, delete `*.old` on first healthy start; runtime swap before app zip extraction, abort app update if `minimumDistroVersion` is not met
- [ ] Windows cabinet: `win32\java` shared by server, client and `VPin-Studio-App.exe` → swap only in `update-server.bat` once all are stopped (rename as lock test, retry, else next restart); standalone client swaps in `update-client-windows.bat`
- [ ] macOS: `zulu-25.jre/Contents` → `VPin-Studio.app/Contents/runtime/Contents`, then ad-hoc `codesign --force --deep -s -` + `xattr -cr`; read-only/translocated bundle → DMG hint. Verify the Azul layout matches jpackage on x64 + arm64
- [ ] REST: `GET /system/runtime`, `/system/runtime/{version}/download/start`, `/system/runtime/download/status`, `/system/runtime/install`; server update also stages the runtime when needed

### UI
- [ ] Update dialog: server/client runtime rows (`Zulu 25.34.17 → 25.38.201`), exact progress from manifest size
- [ ] Preferences/system info: runtime version, path, managed flag, "Update runtime" button; toolbar badge for recommended runtime updates
- [ ] i18n keys `updater.runtime_*` in all bundles

### Open questions
- Recommended runtime automatically with every app update, or only when forced + manual button otherwise?
- Azul CDN only, or re-host runtimes as release assets (~400 MB per release)?
- Linux servers under systemd with their own `ExecStart` → document
