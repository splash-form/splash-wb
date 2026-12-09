# Objective

Build and publish the SPLASH WorkBench (Splash-WB, repo `splash-wb`) as downloadable, self-updating
installers for **Windows, macOS and Linux**, each with its **own Java runtime** (nothing else to
install), using **Hydraulic Conveyor**; and give a fresh installation a **first-run setup** that
helps the user check out the minimum content it needs:

* the openEHR BMM models: https://github.com/splashlang/openehr-bmm;
* the SPLASH terminology repository: https://github.com/splashlang/terminology;
* the SPLASH knowledge repository: https://github.com/splashlang/knowledge (the units, in its `units`
  folder);
* the CKM master repository, https://github.com/splashlang/splash-ckm: the openEHR CKM mirror in
  SPLASH master format, as the first archetype library.

This supersedes the packaging parts of Task21 (amm-tools `.claude/Task21.md`), whose route B
(Conveyor) is now the choice; its workspace and manifest ideas are carried into the first-run
setup below. See also the strategy note `Workbench-distribution-strategy.md` (section "If Java
can't be distributed to user laptops": this task assumes a bundled private runtime is acceptable).

## Decisions taken

* Three target platforms: Windows x64, macOS (Intel and Apple Silicon), Linux x64.
* A bundled, trimmed Java runtime (jlink): Java 21 (see 1, Java version).
* Updates checked in the background: never delaying the start (`app.updates = background`).
* The config file in the usual place of each platform (see 2, Where files go).
* The code repositories move to a pull-request workflow (Lean Gitflow or similar; see 3).
* The setup clones the `main` of the content repositories (the newest content).
* The default workspace folder is `~/SPLASH`.
* Conveyor, building all platforms from one Linux machine (CI runner or developer machine).
* Releases on GitHub Releases of `github.com/splash-form/splash-wb`; the tools are open source
  (AGPL 3), which Conveyor licenses free of charge.
* The content repositories are public, cloned anonymously over HTTPS.

## What Conveyor provides (from its documentation)

Checked on conveyor.hydraulic.dev (the pages showed a "not the latest version" banner: re-check
versions and names when implementing).

* **Gradle integration:** plugin `dev.hydraulic.conveyor` (2.0 at the time of reading; check the
  Gradle plugin portal), from the repository `https://maven.hq.hydraulic.software`, declared in
  `pluginManagement` of `settings.gradle.kts`. It reads the main class, JVM options, description and
  vendor from the Compose Desktop plugin, and writes `generated.conveyor.conf` (task
  `generateConveyorConfig`/`writeConveyorConfig`; `printConveyorConfig` prints it), included by the
  hand-written `conveyor.conf`.
* **JDK:** taken from the Gradle Java toolchain (17), or an explicit
  `include required("/stdlib/jdk/17/openjdk.conf")` (not both). `app.jvm.modules` defaults to
  `[ detect ]` (jdeps); modules used only by reflection are added with `modules += ...`;
  `conveyor make processed-jars` shows those detected.
* **Packages:**
  * Windows: MSIX with `.appinstaller` (auto-update), a small installer EXE, a plain zip (no
    updates);
  * macOS: zipped `.app` for Intel and ARM separately (no DMG, no universal binary), with Sparkle
    update feeds;
  * Linux: `.deb` in an apt repository (the update site), and a `.tar.gz` (no updates).
* **Signing:** Windows Authenticode (certificate file, HSM, or cloud signing such as Azure Trusted
  Signing); macOS Developer ID Application certificate and notarization with an App Store Connect
  API key. Without certificates, Conveyor self-signs: usable for testers (Windows needs a local
  admin to trust the certificate; macOS needs a launch script to get past Gatekeeper).
* **Updates:** `app.updates` = `background` (default), `aggressive` (check at each start, where
  possible), `aggressive-if-possible`, `manual`, `none`. Windows updates MSIX apps itself (at most
  hourly); macOS uses Sparkle; Linux uses apt (no aggressive mode).
* **Hosting:** GitHub Releases: `app.vcs-url = "github.com/splash-form/splash-wb"` sets the site to
  `.../releases/latest/download`; `conveyor make copied-site` with
  `app.site.github.oauth-token` uploads the release; optional download page on GitHub Pages
  (`app.site.github.pages-branch`). All generated files (including `metadata.properties`) must be
  uploaded.
* **Licence:** free for open source when `app.vcs-url` points to the source repository; the
  download page should show the "Packaged with Conveyor" badge.
* **Install-time code:** none on Windows or macOS (no install hooks, custom installer pages or
  post-install scripts); Linux `.deb` only (`postinst`). **So the content setup must be done by the
  app itself on first run**, not by the installer (a per-user clone at install time would anyway
  be wrong: installs may run as root or as an admin, not as the user).
* **Runtime:** system properties `app.dir` (the install directory: read-only, never written),
  `app.version`; on Windows, `APPDATA`/`LOCALAPPDATA` are redirected to package-private folders
  by default (`app.jvm.windows.override-appdata-env`), and `$HOME` is the user profile.

## 1. Conveyor build

### Files

* `splash-wb/conveyor.conf` (hand-written, in the repository):

```hocon
include required("generated.conveyor.conf")   // from the Compose app (main class, JVM options, ...)

app {
  display-name = "SPLASH WorkBench"
  fsname = splash-wb
  rdns-name = org.splashform.wb
  vendor = "Ars Semantica"
  license = "AGPL-3.0-only"
  vcs-url = "github.com/splash-form/splash-wb"      // free licence; GitHub Releases site

  icons = "packaging/icons/splash-wb-*.png"          // the SPLASH logo, several sizes

  updates = background                               // checked in the background: never delays the start

  jvm {
    modules += java.naming                           // e.g. for RDF4J, if reflection-only (check)
    options += "-XX:MaxRAMPercentage=50"             // large libraries (the CKM: several GB)
  }

  site.github.oauth-token = ${env.GITHUB_TOKEN}
}

conveyor.compatibility-level = 17                    // as written by `conveyor` for the version used
```

  (Values to confirm against the Conveyor version used; `generated.conveyor.conf` is written by
  Gradle and not committed.)
* `app/build.gradle.kts`: apply `id("dev.hydraulic.conveyor")`; keep the Compose
  `nativeDistributions` for local packaging (`packageDistributionForCurrentOS`).
* `settings.gradle.kts`: the Hydraulic plugin repository in `pluginManagement`.
* `packaging/icons/`: the SPLASH logo as square PNGs (16 … 1024 px), from
  `appUtils/src/main/resources/icons/app/splash-logo.png` (or its source in `splash-media`).

### Version

* One product version, from the git tag `vX.Y.Z` of splash-wb (`splashWbVersion` in
  `gradle.properties` kept equal, or set from the tag by the build), passed to Conveyor
  (`app.version`); shown in Help > About (`app.version` system property, else the build's version).
* MSIX needs `X.Y.Z` numeric; Sparkle compares versions: always increasing.

### The composite build

splash-wb includes `../grammar-tools`, `../bmm-tools` and `../amm-tools` as composite builds, so
the build machine must have all four checked out side by side, at matching refs:

* in CI: four `actions/checkout` steps into one parent directory; the refs of the three back-end
  repos recorded in the release notes (and in `metadata` of the release, if useful);
* later, possibly: publish the back-end modules (Maven Central or GitHub Packages) and depend on
  them by version, so that splash-wb builds alone. Not needed for the first releases.

### Java version

Java 21 for the bundled runtime (decided):

* the toolchain of all four repositories moves together (`jvmToolchain(17)` in the
  `convention.build-convention` of each `buildSrc`), since splash-wb builds them as composite
  builds;
* check: Kotlin, Compose Desktop, ANTLR and RDF4J on 21 (RDF4J 5.x is the line for Java 11+; 6.x
  needs 25), all the tests, and the app on the three OSes;
* Conveyor takes the JDK from the toolchain, so nothing else changes in `conveyor.conf`.

### Java modules

* Start with `[ detect ]`, then check the installed app on each OS: what jdeps misses fails only
  at run time (reflection: RDF4J, kotlinx.serialization, Skia/AWT, `java.util.prefs`, `jdk.crypto.ec`
  for HTTPS to GitHub in the first-run clone, ...). Compare with Compose's
  `./gradlew :app:suggestRuntimeModules`, and add what is missing to `app.jvm.modules`.
* Smoke test per OS: start, first-run setup (HTTPS clone), open a library (compile), export (RDF4J),
  Knowledge Resources, Settings (opens the editor).

### Local build

```shell
./gradlew :app:generateConveyorConfig     # writes generated.conveyor.conf
conveyor make site                        # all platforms, self-signed, into output/
```

## 2. First-run setup (in the app)

### When

* On start, when the config file is missing, or has no reference models and no archetype
  libraries: a **Set up workspace** window opens before Home.
* At any time from Home (*Set up workspace...*) and *File > Set up workspace...*, e.g. to add the
  optional content later, or to repair a workspace.

### The workspace manifest

The content to offer is described by a manifest bundled with the app
(`app/src/main/resources/workspace/splash-workspace.json`), tagged with the release, so that a
given app version gets content it was tested with:

```json
{
  "version": 1,
  "repositories": [
    { "name": "openehr", "role": "reference_model", "url": "https://github.com/splashlang/openehr-bmm.git",
      "ref": "main", "dir": "openehr/openehr-bmm", "required": true },
    { "name": "terminology", "role": "terminology", "url": "https://github.com/splashlang/terminology.git",
      "ref": "main", "dir": "splash/terminology", "required": true },
    { "name": "knowledge", "role": "knowledge", "url": "https://github.com/splashlang/knowledge.git",
      "ref": "main", "dir": "splash/knowledge", "required": true },
    { "name": "ckm", "role": "archetype_library", "url": "https://github.com/splashlang/splash-ckm.git",
      "ref": "main", "dir": "openehr/splash-ckm", "required": true,
      "submodules": "optional", "size_mb": 130 },
    { "name": "splash", "role": "reference_model", "url": "https://github.com/splashlang/splashlang-bmm.git",
      "ref": "main", "dir": "splash/splashlang-bmm", "required": false }
  ]
}
```

* `role` decides what the setup writes into the config (below); `required` entries are ticked and
  cannot be unticked; `submodules` says whether the setup clones the submodules: `"optional"` for
  splash-ckm, whose submodule `adl14/CKM-mirror` (the ADL 1.4 originals, ~25 MB) is needed only to
  convert again from ADL 1.4 and for the original sources of the Conversion tab; the converted
  library (`adl2/`) works without it.

### The CKM master repository (splash-ckm)

Fixed (2026-12-08, in the local repository, to be committed and pushed):

* **The submodule URL** in `.gitmodules` is now `https://github.com/openEHR/CKM-mirror.git` (it was
  SSH, which users without GitHub SSH keys cannot clone). Checked: readable anonymously.
* **The generated `adl2-shredded/`** (11,854 files, 84 MB) is no longer tracked, and a
  `.gitignore` covers what the tools generate in a library: `adl2-shredded/`, `gen/`, `reports/`,
  `kg/` (the tools rewrote it when the library was opened, so every checkout would soon have had
  local changes, and updating it, by fetch and fast-forward, would have refused). `logs/` (the
  logs of the last ADL 1.4 conversion) stays in the repository, as a record of it.
* Size: the repository's history ~40 MB, the converted library ~21 MB (`adl2/`); a shallow clone
  without `adl2-shredded/` should be a few tens of MB.
* Later, a newer manifest may be fetched from the release (Task21); not in this task.

### The steps

1. **Workspace folder:** the folder on the user's machine into which the setup clones the content
   repositories, one sub-folder each (`openehr/openehr-bmm`, `splash/terminology`, `splash/knowledge`,
   `openehr/splash-ckm`, ...). Default `~/SPLASH` (`%USERPROFILE%\SPLASH` on Windows); chosen with
   the directory chooser; must be empty or an existing workspace (repositories already there are
   reused, not cloned again: checked by their remote URL).
2. **Content:** the manifest's repositories, with their sizes (where known), required ones ticked.
3. **Check out:** each repository cloned (shallow, depth 1, at its `ref`; submodules if asked),
   with progress per repository and overall, and Cancel; failures shown with their reasons
   (network, proxy, disk space), with Retry.
4. **Configure:** write the config file (`SplashConfig` keys):
   * `reference_model` → `reference_models` (`name` → its directory), the first one
     `current_reference_model`;
   * `terminology` → `terminology.repository`; `knowledge` → `knowledge.repository`;
   * `archetype_library` → `archetype_libraries.locations` (by the library key from its
     `_repo.json`, as File > Add library... does), the first one `current_library_name`;
   * existing members of the config kept (an existing config is updated, not replaced).
5. **Done:** Home opens, listing the new reference models and libraries; opening the CKM library
   compiles it in the background.

### Implementation

* Git: **JGit** (Eclipse, pure Java), so that no git need be installed; HTTPS, anonymous; shallow
  clone; submodules (`SubmoduleInitCommand`/`SubmoduleUpdateCommand`); progress through
  `ProgressMonitor`; `core.longpaths` on Windows; no `core.autocrlf` (line endings kept).
* A new module `workspace` in splash-wb (the manifest, the clone jobs, the config writing; no UI),
  tested without the network (a local bare repository as the remote); the window in `app`,
  a `RunnableToolState` with progress (appUtils).
* Large repositories: the CKM mirror is large; shallow clones keep it down; show the expected size
  from the manifest (`"size_mb"`), and the free space of the target disk.

### Updating content later

*File > Update workspace...*: for each repository of the workspace, fetch and fast-forward
(skipped, with the reason, if it has local changes or has diverged); then the reference models and
libraries are reloaded. (Task21's Workspace menu; can follow the first release.)

### Where files go

* **The config file, in the usual place of each platform** (`SplashConfig.CONFIG_DIR`, grammar-tools
  `grammarUtils`, used by the app and the command-line tools alike):
  * Linux: `$XDG_CONFIG_HOME/splash`, by default `~/.config/splash` (as now: existing configs stay
    where they are);
  * macOS: `~/Library/Application Support/SPLASH`;
  * Windows: `%APPDATA%\SPLASH` (roaming application data).
* **Windows and MSIX:** inside the installed app, Conveyor points `APPDATA` at a package-private
  folder (`app.jvm.windows.override-appdata-env`, default true), while the command-line tools
  (outside the package) see the real one. So that both share the one config file, `SplashConfig`
  uses `USER_APPDATA` (set by Conveyor's launcher to the real `APPDATA`) when present, else
  `APPDATA`. Verify on Windows that writes there are not virtualised (else exclude the folder:
  `app.windows.manifests.msix.virtualization.excluded-directories`).
* No migration from `~/.config/splash` on macOS or Windows (no users there yet).
* **The workspace:** in the user's home (never under `app.dir`, which is read-only).
* **Logs:** the console of the windows as now; a log file next to the config (e.g. `logs/`) would
  help support: separate decision.

## 3. Release pipeline (GitHub Actions)

### Branching and pull requests

The code repositories (grammar-tools, bmm-tools, amm-tools, splash-wb) move to a pull-request
workflow (Lean Gitflow or similar):

* work on short-lived branches, merged into `main` by pull request, after review and the checks;
* a check workflow on every pull request (and push to `main`): `./gradlew build` with the four
  repositories checked out side by side (the other three at their `main`, or at the branch of the
  same name if there is one, for changes across repositories), on Linux; and on `windows-latest` and
  `macos-*` (Task21: paths, case sensitivity, line endings);
* releases tagged on `main` (`vX.Y.Z`), the back-end repositories tagged at the same time (or
  their commits recorded in the release);
* branch protection on `main`: pull requests only, the checks passing.

### The release workflow

On a tag `vX.Y.Z` of splash-wb:

1. Ubuntu runner: check out the four repositories side by side (the three back-end repos at the
   refs given in the workflow, or in a file of splash-wb, e.g. `release/refs.properties`).
2. Set up JDK 17 (for Gradle); install Conveyor (download its Linux package, pinned version).
3. `./gradlew build` (all tests) and `./gradlew :app:generateConveyorConfig`.
4. `conveyor make copied-site`, with the signing keys and the GitHub token from the repository's
   secrets (`CONVEYOR_ROOT_KEY` or the signing certificates, `GITHUB_TOKEN`).
5. The release notes: the changes, and the refs of the back-end repos.

Optionally (Task21): a test matrix on `windows-latest` and `macos-*` running `./gradlew build`, to
catch platform differences (paths, case sensitivity, line endings) before a release.

## 4. Signing

* **Phase 1 (testers):** self-signed (Conveyor's root key, kept as a CI secret); Windows testers need
  a local admin once; macOS testers use the launch script.
* **Phase 2 (public):**
  * macOS: Apple Developer Program membership (organisation: Ars Semantica), a Developer ID
    Application certificate, an App Store Connect API key for notarization;
  * Windows: Azure Trusted Signing (or an OV certificate on an HSM/cloud signer);
  * all as CI secrets, referenced from `conveyor.conf` (`app.mac.certificate`,
    `app.mac.notarization`, `app.windows.signing-key`/cloud signing settings).

## Phases

1. **Conveyor config and local build:** the Java version (21, across the four repositories); the
   plugin, `conveyor.conf`, icons, version; `conveyor make site` on Linux; install and smoke-test
   on the three OSes (self-signed); the Java modules fixed.
2. **First-run setup:** the config file in the usual place of each platform (`SplashConfig`); the
   manifest, the `workspace` module (JGit), the Set up workspace window, the config writing;
   tests.
3. **Pull requests and releases:** the check workflow on pull requests (Linux, Windows, macOS),
   branch protection; the release workflow, GitHub Releases, the download page.
4. **Signing and notarization** (phase 2 of signing), once the certificates exist.
5. **Updates:** a second release, checking the update on each OS (MSIX, Sparkle, apt).

## Open questions

None at present.
