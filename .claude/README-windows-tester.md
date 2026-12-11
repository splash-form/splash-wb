# SPLASH WorkBench: Windows test install

For the first smoke test of the Windows package (Task23, Phase 1). The app is self-signed (no
trusted certificate yet), and there is no release site yet, so it is installed from the files.

## Files

From `output/` of `conveyor make site` (splash-wb):

* `splash-wb-<version>-windows-amd64.zip`: the app, unzipped and run; no admin rights, no
  certificate, no updates;
* `splash-wb-<version>.x64.msix` and `splash-wb.crt`: the installed form (as users will get it),
  which needs the certificate trusted by an administrator, once per machine.

Both hold the app with its own Java runtime: nothing else to install. (`splash-wb.exe`, the small
installer, and `install.ps1` download from the release site: they work only once a release is
published.)

## Install

### A. The zip (no admin rights)

1. Unzip it into your profile, e.g. `%USERPROFILE%\Apps\splash-wb`.
2. Run `bin\SPLASH WorkBench.exe`. If the zip was downloaded, SmartScreen may say "Windows
   protected your PC": More info > Run anyway.

To see the output and any start-up errors, run it from PowerShell:

```powershell
& "$env:USERPROFILE\Apps\splash-wb\bin\SPLASH WorkBench.exe"
& "$env:USERPROFILE\Apps\splash-wb\bin\SPLASH WorkBench.exe" --cfg <config file>
```

Uninstall: delete the folder.

### B. The MSIX (admin rights, once)

1. Trust the certificate, in PowerShell run as administrator (once per machine; the certificate
   stays the same across builds):

   ```powershell
   Import-Certificate -FilePath .\splash-wb.crt -CertStoreLocation Cert:\LocalMachine\TrustedPeople
   ```

2. Install (as yourself, no admin needed): double-click the `.msix` (App Installer), or

   ```powershell
   Add-AppxPackage .\splash-wb-0.1.0.x64.msix
   ```

3. Start "SPLASH WorkBench" from the Start menu.

Installed from the file, it does not update itself. Uninstall: Settings > Apps, or
`Get-AppxPackage *SplashWb* | Remove-AppxPackage`.

The MSIX is the more useful test: only there does Windows redirect `APPDATA` to a folder of the
package, which matters for where the config file goes (Phase 2).

## Content and config

The first-run setup (cloning the content, writing the config) is not done yet (Phase 2), so for
now:

1. Clone the content (git needed for now), e.g. into `%USERPROFILE%\SPLASH`:

   ```powershell
   mkdir $env:USERPROFILE\SPLASH; cd $env:USERPROFILE\SPLASH
   git clone https://github.com/splashlang/openehr-bmm.git openehr/openehr-bmm
   git clone https://github.com/splashlang/terminology.git splash/terminology
   git clone https://github.com/splashlang/knowledge.git splash/knowledge
   git clone https://github.com/splashlang/splash-ckm.git openehr/splash-ckm
   ```

2. Write the config file, `%USERPROFILE%\.config\splash\splash-wb.cfg.json` (the Linux location,
   under the profile, until Phase 2), with your user name in the paths; forward slashes are fine
   (the app adds the rest of its keys):

   ```json
   {
     "global_logging_level": "warn",
     "reference_models": { "openehr": "C:/Users/<you>/SPLASH/openehr/openehr-bmm" },
     "current_reference_model": "openehr",
     "archetype_libraries": {
       "locations": { "SPLASH-CKM": "C:/Users/<you>/SPLASH/openehr/splash-ckm" }
     },
     "terminology": {
       "repository": "C:/Users/<you>/SPLASH/splash/terminology",
       "namespaces": { "oe": "org.openehr", "splash": "org.splashform", "snomed": "org.snomed", "loinc": "org.loinc" }
     },
     "knowledge": { "repository": "C:/Users/<you>/SPLASH/splash/knowledge" }
   }
   ```

## Smoke test

* It starts; Help > About shows the version (e.g. "Version 0.1.0").
* A Model window loads the reference model (openEHR).
* The SPLASH-CKM library opens and compiles (it can take a while).
* An export from the Tools menu runs (it needs RDF4J).
* The Knowledge Resources window opens, with the Terminology and Units trees.
* File > Settings... opens the config file in the default editor.
* Exit, then start again: the windows open again where they were.
* Note where the config file was read and written (MSIX: `%USERPROFILE%\.config\splash`, or
  somewhere under `%LOCALAPPDATA%\Packages\...`).

Report what fails, with the PowerShell output, the Windows version, and which install (zip or
MSIX).
