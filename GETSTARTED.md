## Required Software

- JDK + FX 11 Zulu (https://www.azul.com/core-post-download/?endpoint=zulu&uuid=53d3549c-3cb6-44bc-bc7d-3618746dada5)
- Inno Installer 6 (the installer must be added to the windows PATH).


## Required Repositories

- https://github.com/syd711/vpin-studio
- https://github.com/syd711/vpin-mania-rest-client (private)
- https://github.com/syd711/vpin-studio-popper-client (private)


## Installation Steps

- Clone all 3x repositories
- **Copy [jinput-dx8_64.dll](resources/jvm/jinput-dx8_64.dll) into the bin folder of your JDK FX.**
- Inside the **vpin-studio** project, run the maven build for the module **vpin-connector-assets**.
- Maven build the **vpin-studio-popper-client** project.
- Maven build the **vpin-mania-rest-client** project **with skip tests!!!**.

The **vpin-studio** project should build now, even without a maven build.

Edit the file **resources/system.properties** and paste the following entries there.
Adapt the pinupSystem path.

```
The file#Sat Apr 08 12:27:44 CEST 2023
pinupSystem.installationDir=C\:\\vPinball\\PinUPSystem
#visualPinball.installationDir=C\:\\vPinball\\VisualPinball
#pinballX.installationDir=C\:\\PinballX
``` 

## Execution

Assuming you use IDEA:

- Execute the Studio Server DEV runtime config.
- Start the Studio via the provided runtime config.

## How to update pinemhi

- Check the method PINEmHiService#checkForUpdates method
- Download and extract the new pinemhi into the resources folder.
- Update the version in the file **scoringdb.json**.
- Upload everything on main.

## How to release

- Use the _setVersion_ script on the command line to apply the new version, e.g. "setVersion.bat 1.3.5".
- Push everything.
- Go to github actions and trigger the workflow job, this will build a release draft to review.
- Manually publish the drafted release.
- Copy the RELEASE_NOTES.md content into the **anncouncement** channel of Discord and write some nice words. Note that the markup is the same. **If the text is too long just split it and press PUBLISH after every message**.
- Close all resolved tickets on github.
- Clear the RELEASE_NOTES.md afterwards to start with the next version by created the corresponding **rc** branch.

## How to update the Java runtime

The bundled Zulu JRE (with JavaFX) is defined only in **runtime.json** in the repository root: `distroVersion`
(recommended runtime), `javaVersion`, `minimumDistroVersion` (what the release's jars need) and, for every platform
(`windows-x64`, `linux-x64`, `macos-x64`, `macos-aarch64`), the download `url`, `sha256` and exact `size`. The Maven
build, the GitHub workflow and the Studio updater all read this file, so never hardcode a `zulu…` file name anywhere
else. Installed clients compare their runtime with the `runtime.json` of the latest GitHub release: the
"Update Server Runtime" / "Update Client Runtime" buttons in **Preferences → Help & Support → Java Runtime** are only
enabled when it contains a newer `distroVersion` of the same Java major version.

- Go to github actions and trigger the **Bump Java Runtime** workflow (input: the Java major version, e.g. 25). It
  looks up the latest Zulu JRE in the Azul Metadata API and opens a pull request with the new **runtime.json**.
  - To edit the file by hand instead: take the `sha256` from the Azul Metadata API
    (`https://api.azul.com/metadata/v1/zulu/packages/<package_uuid>`), but the `size` from the `Content-Length` of the
    download URL (the size reported by the API is rounded and would fail the verification).
- Leave `minimumDistroVersion` unchanged, unless the new jars really need the new runtime (e.g. a new Java major
  version). In that case the runtime is installed together with the app update, and the app update is aborted if the
  runtime cannot be installed. A new Java major version is never offered as a runtime-only update.
- Merge the pull request and mention the runtime update in the RELEASE_NOTES.md.
- Release as usual: **runtime.json** is attached to every release, users get the update buttons after the release.
- For a runtime-only update between two releases (e.g. a security patch): upload the new **runtime.json** to the
  current latest GitHub release, replacing the existing asset. Installed clients pick it up within an hour or when
  "Check" is pressed in the Java Runtime preferences.



## How to update nvrams

- Copy new resetted nvram files to **resources/nvrams**.
- Open the NVRamSynchronizer from the tools module and adapter author and target folder for the nvrams project. You need to clone this separately. The nvram project is supposed to be cloned next to the vpin-studio folder.
- Run the synchronizer.

## How to setup SceneBuilder

- Download SceneBuilder and link it in idea by doing a right click on a fxml file.
- Add jar: In the left outliner, press the tiny gear icon. Add a jar from the local system and select vpin-studio-commons.jar.
- Add jar: In the left outliner, press the tiny gear icon. Add a jar from the local system and select vpin-studio-ui.jar.
- Add the following icon sets:
  - https://kordamp.org/ikonli/cheat-sheet-materialdesign2.html#_s_materialdesigns
  - https://kordamp.org/ikonli/cheat-sheet-bootstrapicons.html
  - https://kordamp.org/ikonli/cheat-sheet-simplelineicons.html

## How to setup jinput

- search for the file jinput-dx8_64.dll in the workspace
- copy this into the bin folder of the JDK you are using