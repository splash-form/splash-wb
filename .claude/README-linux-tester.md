# SPLASH WorkBench: Linux test install

For the first smoke test of the Linux packages (Task23, Phase 1), x64 only. There is no release
site yet, so the app is installed from the files.

## Files

From `output/` of `conveyor make site` (splash-wb):

* `splash-wb-<version>-linux-amd64.tar.gz`: the app, unpacked and run; no root, no updates;
* `ars-semantica-splash-wb_<version>_amd64.deb`: the installed form, as users will get it
  (Debian, Ubuntu and derivatives), with updates through apt once releases are published.

Both hold the app with its own Java runtime: nothing else to install.

## Install

### A. The tar.gz (no root)

```bash
mkdir -p ~/opt && tar xzf splash-wb-0.1.0-linux-amd64.tar.gz -C ~/opt
~/opt/splash-wb-0.1.0/bin/splash-wb
~/opt/splash-wb-0.1.0/bin/splash-wb --cfg <config file>     # with another config file
```

Run from a terminal, it shows its output and any start-up errors. No desktop entry or menu item.
Uninstall: delete the folder.

### B. The .deb (sudo)

```bash
sudo apt install ./ars-semantica-splash-wb_0.1.0_amd64.deb
```

* It installs into `/usr/lib/ars-semantica/splash-wb`, with `splash-wb` on the path
  (`/usr/bin/splash-wb`) and "SPLASH WorkBench" in the desktop's applications.
* It depends on `libasound2t64` (Ubuntu 24.04+, Debian 13+); on older releases (e.g. Ubuntu 22.04,
  which has `libasound2`) the install fails: use the tar.gz there, and report it.
* It also adds its update site to apt (`/etc/apt/sources.list.d/ars-semantica-splash-wb.sources`,
  with its key in `/etc/apt/trusted.gpg.d/`), the GitHub release site, which does not exist yet:
  until then `apt update` reports an error for it. Harmless; to silence it, remove that
  `.sources` file (installing the package again restores it).

Uninstall: `sudo apt remove ars-semantica-splash-wb` (`purge` also removes the apt source and key).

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

2. Write the config file, `~/.config/splash/splash-wb.cfg.json` (if you already have one, from the
   tools built from source, the app uses it as it is), with your home directory in the paths
   (the app adds the rest of its keys):

   ```json
   {
     "global_logging_level": "warn",
     "reference_models": { "openehr": "/home/<you>/SPLASH/openehr/openehr-bmm" },
     "current_reference_model": "openehr",
     "archetype_libraries": {
       "locations": { "SPLASH-CKM": "/home/<you>/SPLASH/openehr/splash-ckm" }
     },
     "terminology": {
       "repository": "/home/<you>/SPLASH/splash/terminology",
       "namespaces": { "oe": "org.openehr", "splash": "org.splashform", "snomed": "org.snomed", "loinc": "org.loinc" }
     },
     "knowledge": { "repository": "/home/<you>/SPLASH/splash/knowledge" }
   }
   ```

## Smoke test

* It starts; Help > About shows the version (e.g. "Version 0.1.0").
* A Model window loads the reference model (openEHR).
* The SPLASH-CKM library opens and compiles (it can take a while).
* An export from the Tools menu runs (it needs RDF4J).
* The Knowledge Resources window opens, with the Terminology and Units trees.
* File > Settings... opens the config file in the default editor (`xdg-open`).
* File > Exit, then start again: the windows open again where they were.
* .deb: the app is in the desktop's applications, with the SPLASH icon, and its windows are grouped
  under it in the dock or task bar.

Report what fails, with the terminal output, the distribution and its version, the desktop
(GNOME, KDE, ...) and the session type (X11 or Wayland: `echo $XDG_SESSION_TYPE`), and which
install (tar.gz or .deb).
