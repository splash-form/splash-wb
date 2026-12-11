# SPLASH WorkBench: macOS test install

For the first smoke test of the macOS package (Task23, Phase 1). The app is self-signed and not
notarized, and there is no release site yet, so it is installed by hand.

## Files

From `output/` of `conveyor make site` (splash-wb), the zip for the Mac's processor (`uname -m`):

* Apple Silicon (`arm64`): `splash-wb-<version>-mac-aarch64.zip`
* Intel (`x86_64`): `splash-wb-<version>-mac-amd64.zip`

Each holds `SPLASH WorkBench.app`, with its own Java runtime: nothing else to install.
(`launch.mac`, Conveyor's install script, downloads from the release site: it works only once a
release is published.)

## Install

As `launch.mac` does, by hand:

```bash
cd ~/Applications            # or /Applications; ~/Applications needs no admin rights
ditto -x -k ~/Downloads/splash-wb-0.1.0-mac-aarch64.zip .
xattr -r -d com.apple.quarantine "SPLASH WorkBench.app"
open "SPLASH WorkBench.app"
```

* Unzip with `ditto` (keeps the app's symlinks and signature intact).
* The `xattr` step is the important one: a copy received by browser, mail or chat is quarantined,
  and Gatekeeper then says the app "is damaged" or "can't be opened". Harmless if not quarantined.

To see the output and any start-up errors, run it from a terminal:

```bash
~/"Applications/SPLASH WorkBench.app/Contents/MacOS/SPLASH WorkBench"
~/"Applications/SPLASH WorkBench.app/Contents/MacOS/SPLASH WorkBench" --cfg <config file>
```

Uninstall: delete the `.app`.

## Content and config

The first-run setup (cloning the content, writing the config) is not done yet (Phase 2), so for
now:

1. Clone the content, e.g. into `~/SPLASH`:

   ```bash
   mkdir -p ~/SPLASH && cd ~/SPLASH
   git clone https://github.com/splashlang/openehr-bmm.git openehr/openehr-bmm
   git clone https://github.com/splashlang/terminology.git splash/terminology
   git clone https://github.com/splashlang/knowledge.git splash/knowledge
   git clone https://github.com/splashlang/splash-ckm.git openehr/splash-ckm
   ```

2. Write the config file, `~/.config/splash/splash-wb.cfg.json` (still the Linux location on macOS
   until Phase 2), with your home directory in the paths (the app adds the rest of its keys):

   ```json
   {
     "global_logging_level": "warn",
     "reference_models": { "openehr": "/Users/<you>/SPLASH/openehr/openehr-bmm" },
     "current_reference_model": "openehr",
     "archetype_libraries": {
       "locations": { "SPLASH-CKM": "/Users/<you>/SPLASH/openehr/splash-ckm" }
     },
     "terminology": {
       "repository": "/Users/<you>/SPLASH/splash/terminology",
       "namespaces": { "oe": "org.openehr", "splash": "org.splashform", "snomed": "org.snomed", "loinc": "org.loinc" }
     },
     "knowledge": { "repository": "/Users/<you>/SPLASH/splash/knowledge" }
   }
   ```

## Smoke test

* It starts; Help > About shows the version (e.g. "Version 0.1.0").
* A Model window loads the reference model (openEHR).
* The SPLASH-CKM library opens and compiles (it can take a while).
* An export from the Tools menu runs (it needs RDF4J).
* The Knowledge Resources window opens, with the Terminology and Units trees.
* File > Settings... opens the config file in the default editor.
* The menus and window placement behave like a Mac app; Cmd-Q quits cleanly; the windows open
  again on the next start.
* Updates: the app may check for updates (Sparkle) at the release site, which does not exist yet:
  report any error it shows.

Report what fails, with the terminal output, the macOS version and the processor.
