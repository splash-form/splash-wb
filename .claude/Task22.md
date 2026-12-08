# Objective

Make the SPLASH tools' desktop GUI a single application, the **SPLASH WorkBench** (short name
**Splash-WB**; the long form in window titles, the About box, etc.), in its own repository,
**splash-wb** (the name of the software and its repo, lower case), separated from the back-end code; and restructure
its code for maintainability, sharing what the workbenches have in common.

This is the preparation for the delivery of Task21 (amm-tools `.claude/Task21.md`), whose
installers and updates are of this app.

## Decisions taken

* One app, with a **window kind** per kind of thing worked on:
  * **Model** windows: BMM repositories (today's BMM workbench);
  * **Library** windows: archetype libraries (today's archetype workbench);
  * **Knowledge Resources** windows: the terminology and units repositories. The Terminology
    and Units tabs added to the left panels of both workbenches (Task20) move into this window, and
    are removed from the other two.

  Each kind also has its tool windows (TODO/FIXME, Publish, Export, ADL 1.4 conversion, ...).
* The app and all UI code are in the new repo `splash-wb`; the back-end repos (grammar-tools,
  bmm-tools, amm-tools) have no Compose code. The dependency direction is grammar-tools →
  bmm-tools → amm-tools → splash-wb.
* splash-wb starts clean: no git history carried over from bmm-tools or amm-tools.
* Before the app shell is built, a clean-code review of the separated GUI, looking for common
  elements to share (see Review), to maximise maintainability.
* Licence: AGPL 3 (as amm-tools).
* No standalone launchers: the BMM workbench and the archetype workbench become libraries of the
  app (no `main`, no packaging of their own).
* One Knowledge Resources window for the app, with two tabs on the left, Terminology and Units.
* The shared application elements go in a new module, `appUtils`, between `workbenchUi` and the
  app.

## Phase 1: the repo split (done, not yet committed)

* `splash-wb` (`../splash-wb`, a new git repo, branch `main`, no commits yet) holds:
  * `workbenchUi`, `bmmUi`, `terminologyUi`, `bmmWorkbench` (from bmm-tools);
  * `awbGui` (from amm-tools);
  * a `buildSrc` and `gradle.properties` as in the sibling repos (`splashWbVersion` 0.1.0, and the
    sibling repos' versions);
  * `settings.gradle.kts`, including `../grammar-tools`, `../bmm-tools` and `../amm-tools` as
    composite builds; the back-end modules are referenced by coordinate
    (`org.splashform:<module>:<version>`);
  * `CLAUDE.md`, with the GUI parts of the CLAUDE.md files of bmm-tools and amm-tools.
* bmm-tools and amm-tools (branch `splash-wb-split` in each): the modules removed, with their
  entries in `settings.gradle.kts`, Google's Maven repository (needed only by Compose), and the GUI
  parts of their CLAUDE.md files (replaced by a pointer to splash-wb).
* Checked: `./gradlew build` of splash-wb passes (workbenchUi 12 tests, bmmUi 4, terminologyUi 4,
  bmmWorkbench 51, awbGui 29); amm-tools builds; bmm-tools builds (its `terminology` tests fail on
  the terminology repo's uncommitted renames of the IANA code sets, `media-types` → `media_types`,
  unrelated to the split).
* Licence: AGPL 3 (bmm-tools is GPL 3, amm-tools AGPL 3).

## Review: the separated GUI

About 14,500 lines: `workbenchUi` 3.6k, `bmmUi` 0.3k, `terminologyUi` 0.7k, `bmmWorkbench`
4.5k, `awbGui` 5.4k. The two workbenches were built in parallel, the second following the first,
so most of their application-level code is the same code twice, with small drifts. The views
proper (class pages, archetype pages, trees) are specific and well separated; the duplication is
in the frame around them.

### Findings

1. **Application object** (`WorkbenchApp`, `AwbApp`): the same structure: config, `windows`
   (a state list), `openInitialWindows` from the saved windows, `openWindow` (one window per
   resource; an existing one brought to the front), `closeWindow` (the last one ends the app),
   `exit` saving the windows, `windowShowing`, `saveWindows`, `useCompiler` (a mutex),
   `reloadConfigIfChanged`, `saveConfig`. Drifts: only the BMM workbench asks about unsaved edits
   before closing; only the AWB brings an existing window to the front from `openWindow`.
2. **Two compiler locks over shared singletons**: `BmmEnv`, `ArchetypeEnv` and `TerminologyEnv`
   are process-wide objects. Each app has its own `Mutex` around its compiler. In one process, a
   Model window recompiling a BMM repository (`BmmEnv.registerRepository`, `loadRepository`) would
   race with a Library window using the same reference models (`ArchetypeEnv.loadReferenceModels`
   reads `bmmwb.cfg.json` into `BmmEnv`). The app needs **one** owner of these back-end
   environments, with one lock, and change notifications (e.g. a library window told when a
   reference model it uses is recompiled).
3. **Config files** (`WorkbenchConfig`, `AwbConfig`): about 90 lines are identical: the file,
   `loadError`, the modification-time check (`isChanged`, `reloadIfChanged`), the atomic save
   (temporary file and move), lenient JSON, keeping unknown members, `logging-level`, and the
   `windows` member (x, y, width, height and a resource key; two `WindowConfig` classes, one with
   a `WindowPlacement`, one flat). Their tests repeat the same cases.
4. **Window kinds**: `WorkbenchWindow` and `AwbWindow` are both `PlacedWindow`s with a state, an
   initial resource and a `config()`; the window composables (`WorkbenchWindowView`,
   `AwbWindowView`) are the same frame: title `"<App> - <resource>"`, icon, `PlacedWindowEffects`,
   `ReloadConfigOnFocus` (two copies), expand the console on a config error, open the initial
   resource, menu bar, theme, content, then the window's tool windows.
5. **Tool windows**: seven (`TodoWindow`, `PublishWindow`, `TodoToolWindow`, `Adl14ToolWindow`,
   `Adl14CodesToolWindow`, `LibraryToolWindow` ×3) repeat the same frame: `isOpen`,
   `frontRequests` (bring to front on reopen; missing in `LibraryToolWindow`), a title
   `"<tool> - <resource>"`, a remembered size, `alwaysOnTop` for some, theme and `Surface`. Their
   states repeat `isOpen`/`open()`/`frontRequests`; the runnable ones (Export, Reports, Knowledge
   graph, ADL 1.4 conversion, Publish) also repeat `progress`/`isRunning`/`result`/`cancel` and the
   run controls.
6. **Tabs**: two idioms for sub-tabs: the BMM class page uses `TabbedPane(closable = false)` with
   the content in each `Tab`; the archetype page uses `subTabs` (tabs with empty content) and
   `SubTabbedPane` with `ToggleChip`s and a `page(id)` lambda. The main tab areas both
   use `TabsState`, but reopening tabs (`reopenTabs`, saved tab ids) and the opening of knowledge
   tabs (`knowledgeTabId` → `knowledgeTab`) are written in each state class. `subTabs`,
   `SubTabbedPane` and `ToggleChip` are generic, but live in `awbGui/ArchetypePage.kt`.
7. **Left panel**: both are a `MiniTabs` header over a `TreeView` or a `KnowledgePane`, written
   twice (`LeftPanel`, `LibraryPanel`/`TreeKindTabs`); the knowledge part goes with the Knowledge
   Resources window.
8. **Resource selector**: `ReferenceModelSelector` and `LibrarySelector` are the same drop-down
   (name and path, ✓ for the one shown, ↗ "shown in another window", choosing one opens it or
   brings its window to the front), with different sizes. Also the same constants
   (`DROP_DOWN_ARROW`, `CHECK_MARK`, `OTHER_WINDOW_MARK`, `SELECTOR_*`) twice.
9. **Language**: two `LanguageSelector`s with different behaviours. The BMM workbench keeps the
   language in its config (`language`); the AWB keeps it per window, not saved, and offers the
   artefact's languages, or the terminologies' when a knowledge tab is selected. With one app,
   the language (and the Id-coding setting) should be app-wide settings, with a per-window
   override in the Library window for the artefacts' languages.
10. **Platform helpers**, duplicated or near-duplicated: `openInEditor` (×2), `showInFileManager` /
    `openFolder` (one with the D-Bus `FileManager1` call, one without), `chooseDirectory` (×2),
    `appIcon` (×2), the `xdg-open` fallback (Linux only; on macOS and Windows `Desktop` does the
    job, and Task21 needs both tested).
11. **Small composables duplicated**: `StatusBar` (identical), `CentredText` (×2), the themes
    (`WorkbenchTheme`, `AwbTheme`, identical), `ConfirmationDialog` (BMM) and the AWB's
    `AlertDialog`s (library addition error, About), the File > Config... action (`editConfig` ×2).
12. **Console**: the BMM workbench uses `ConsolePane` (under the panes); the AWB `ConsoleFrame`
    (pinned, or lying over the panes). One behaviour for all windows.
13. **Knowledge state**: a `KnowledgeState` per window, but `TerminologyEnv` is global:
    Reload in one window reconfigures the repositories for all, while the other windows keep the
    old `access`. One app-wide knowledge state, owned by the Knowledge Resources window kind,
    fixes this.
14. **Large state classes**: `WorkbenchState` (844 lines) and `LibraryState` (420, plus
    `ArchetypeTabs`) each mix window chrome (console, status, confirmation, tool windows, tabs,
    left panel) with the domain (repository, library, compile). Separating a common window state
    from the domain state makes both smaller and testable on their own.
15. **Names**: the main files are named after the old apps (`BmmWorkbench.kt` with `main`,
    `ArchetypeWorkbench.kt` with `main`, titles "BMM Workbench", "Archetype Workbench", About
    "SPLASH Workbench"). The window titles become `"SPLASH WorkBench - <resource>"` (or a kind
    prefix, e.g. `"SPLASH WorkBench - Model: openehr"`).

### Proposed shared elements

In a new module `appUtils` (generic, no domain; on `workbenchUi`, which stays purely
components):

* `JsonConfigFile`: the file handling of finding 3 (load, `isChanged`, `reloadIfChanged`, atomic
  save, unknown members kept, lenient JSON), with the domain configs as subclasses or delegates
  reading and writing only their own members; and one `WindowConfig` (resource key and
  `WindowPlacement`) with its JSON.
* `AppWindow<S>`: the window frame of finding 4 (a `PlacedWindow` with a state, its initial
  resource, `config()`), and a `WorkbenchWindowFrame` composable (title, icon, placement effects,
  config reload on focus, console on config error, menu bar slot, theme, content slot, tool
  windows slot).
* `ToolWindowState` (`isOpen`, `open()` bringing to the front, `close()`), `RunnableToolState`
  (`progress`, `isRunning`, `result`, `run()`, `cancel()`, on a coroutine scope) and a
  `ToolWindow` composable (title, size, `alwaysOnTop`, front requests, theme, `Surface`), with
  `RunControls`, `ProgressLine`, `SettingRow`, `Note`.
* Tabs: one sub-tab idiom (`SubTabs` with `ToggleChip`s, from awbGui, or `TabbedPane` with
  `closable = false`; proposed: keep both looks, but one `TabsState`-based API), and the saving
  and reopening of tabs by id in `TabsState`.
* `ResourceSelector`: the drop-down of finding 8.
* `Platform`: `openInEditor`, `showInFileManager`, `chooseDirectory`, `appIcon`, with the
  macOS/Windows/Linux fallbacks in one place.
* `WorkbenchTheme`, `StatusBar`, `CentredText`, `ConfirmationDialog` (with an optional
  alternative), `MessageDialog`, `AboutDialog`.

In the app module:

* `SplashWbApp`: the one application object: the app config (workspace, language, Id-coding,
  update check, window list of all kinds), the window registry of all kinds, exit (asking about
  unsaved edits in any window), and the **back-end environment owner** of finding 2: one lock for
  the compilers, the BMM repositories compiled once and shared, change notifications.
* `ModelWindowState`, `LibraryWindowState`, `KnowledgeWindowState`: the domain states, on a common
  `WindowState` (console, status, confirmation, tool windows, tabs).

## Phase 2: shared elements (refactoring, behaviour kept) (done, not yet committed)

Done on branch `phase2-app-utils`: the module `appUtils` (see CLAUDE.md), and `CentredText`,
`ToggleChip`, `subTabs`, `SubTabbedPane` moved to `workbenchUi`. Both workbenches use them; their
duplicated config file handling, platform helpers, theme, status bar, dialogs, tool window frames
and states, window frames and resource drop downs removed. Changes of behaviour, all small: every
tool window comes to the front when opened again (the Export, Reports and Knowledge graph windows
did not); the BMM workbench's reference model drop down has the archetype workbench's look (height,
width, ellipsis); "Open folder" buttons go through `Platform.showInFileManager`. Tests: appUtils 2
(new), workbenchUi 12, bmmUi 4, terminologyUi 4, bmmWorkbench 51, awbGui 29; both workbenches start
and load their resources. Left for Phase 3, where they become app-level: File > Config... (`editConfig`,
in both), the language selectors, the console behaviour, and the two state classes' window chrome.


Create `appUtils`, and extract the shared elements above from `bmmWorkbench` and `awbGui` into
it (the generic components, e.g. `ToggleChip`, `SubTabbedPane`, into `workbenchUi`), one group at
a time (config file; platform helpers and small composables; tool windows; window frame; resource
selector; tabs), each with the tests passing, before the app is built. The two workbenches keep
running as they are meanwhile (`./gradlew :bmmWorkbench:run`, `:awbGui:run`), until the app
replaces them in Phase 3.

## Phase 3: the app shell (done, not yet committed)

Done on branch `phase3-app`: the module `app` (`org.splashform.wb`, see CLAUDE.md), `AppHost`,
`WindowKind`, `SingleKindHost` and `AboutWindow` in `appUtils`; `WorkbenchApp` and `AwbApp` are
window kinds on the host (one compiler lock), their `main`s and packaging removed, their window
composables public (`ModelWindows`, `LibraryWindows`), their menus with the app's File items, Exit,
Window and Help; the About dialog of the Library windows replaced by the app's About window.
The app config is `splash-wb.cfg.json` (logging level, Home window); the windows of each kind stay
in its own config. Not done here, left for Phase 4 or later: the app-wide language and Id-coding
(still per kind), File > Config... per kind, the console behaviour, notifying Library windows when
a reference model is recompiled in a Model window (the lock only serialises them), and splitting
the window chrome out of the two state classes. Tests: app 2 (new); the others as before; the app
runs (Model, Library and Home windows, Window menu, Exit saving all three configs).

Then all config was moved into one file, `~/.config/splash/splash-wb.cfg.json`, for all the
SPLASH tools (the app and the command-line tools of bmm-tools and amm-tools): `SplashConfig`
(grammar-tools `grammarUtils`: location, layout, migration from `bmmwb.cfg.json` and
`awb.cfg.json`), `ConfigSection` (appUtils) for the sections of the kinds of windows
(`WorkbenchConfig`, `AwbConfig`), `SplashWbConfig` owning the file; `awb --cfg <file>` (no more
`--bmm-cfg`), its settings under `archetype_tools`.

Original plan:


* New module `app` (package `org.splashform.wb`; `main`, Compose `nativeDistributions` with
  `packageName = "splash-wb"`, product name "SPLASH WorkBench"):
  * the start screen (Home): the reference models, the libraries, the knowledge resources, recent
    windows;
  * the window kinds Model, Library and Knowledge Resources, each opened from Home, from the
    File menu, or from another window (e.g. "Open in Knowledge Resources" on a value-set link);
  * shared menus: File (New window of each kind, Config..., Close, Exit), Window (the windows
    open), Help (About, later Check for updates); kind-specific menus after;
  * the app config: a new `splash-wb.cfg.json` (app settings and all windows) beside
    `awb.cfg.json` and `bmmwb.cfg.json`, which the CLIs keep using as now;
  * one JVM with one back-end environment owner (finding 2).
* `bmmWorkbench` and `awbGui` become libraries of the app: their `main`s and packaging removed,
  no standalone launchers.

## After Phase 4: File > Settings... (done, not yet committed)

On branch `settings-menu`: one File > Settings... in every window (Model, Library, Home,
Knowledge Resources), formerly File > Config... in the Model and Library windows only, each with
its own `editConfig`: `AppHost.editConfig` (`openConfigInEditor`, saving the file first if there
is none, its failures in the log) and `SettingsItem`. Every window reads the config again on focus
through `AppHost.reloadConfig` (the app's settings, e.g. the language, then each kind's section;
`WindowKind.configSection`, `reloadConfigIfChanged`).

## After Phase 4: window state and consoles (done, not yet committed)

On branch `window-state`: `MainWindowState` (appUtils), the base of `WorkbenchState` and
`LibraryState`, holds what every main window has (console, expanded and pinned; status; loading;
the confirmation asked, with `ask`/`answerConfirmation`/`answerAlternative`), and
`MainWindowLayout` lays out a main window (tool bar, content over the console, status bar,
confirmation dialog). One console behaviour: `ConsoleFrame` (pinnable) in the Model, Library and
Publish windows, View > Console and Pin console in both main windows (`ConsoleMenuItems`);
`ConsolePane` removed.

## Phase 4: the Knowledge Resources window (done, not yet committed)

Done on branch `phase4-knowledge`: `KnowledgeWindow` in the app (one for the app; Terminology and
Units tabs on the left with their search, the resources in tabs, the language selector; File >
Reload; View > Terminology/Units), opened from Home (a third column, Knowledge Resources:
Terminology, Units), the File and Window menus, and the value-set links of the Model windows
(`AppHost.knowledgeLink`: shown and selected in the Terminology tree). The language is app-wide
(`SplashWbApp.language`, the config's top-level `language`, no longer owned by
`WorkbenchConfig`). The Model windows lost their left-panel tabs and Language selector, the Library
windows their Terminology/Units tabs and knowledge tabs (their Language selector is the archetypes'
language, per window); neither module depends on `terminologyUi` any more. Home and Knowledge
Resources are `SingleWindow`s, kept open or not, with their placement, in the config (`home`,
`knowledge`). Tests: app 3 (one new, incl. the value-set link); the rest as before; the app runs
(Knowledge Resources from Home, its trees, language and placement kept on Exit).

Original plan:


* One window for the app: two tabs on the left, Terminology and Units (their trees, with their
  search), the resources in tabs on the right, and the language selector (the app-wide language).
* Removed: the Terminology and Units tabs of the left panels of the Model and Library windows,
  and the knowledge tabs among their tabs.
* Links into it: a value constraint of a feature type (`«openehr.setting»`) in a Model window,
  and later the terminology bindings and value sets of archetypes in a Library window, open the
  resource in the Knowledge Resources window (opening it if need be, and bringing it to the front).

## Open questions

None at present.
