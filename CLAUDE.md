# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

splash-wb is the software of the **SPLASH WorkBench** (short name **Splash-WB**; the long form,
"SPLASH WorkBench", is used in window titles, the About box, etc.): the desktop GUI of the SPLASH
tools (Kotlin/JVM, Compose Multiplatform), separated from the back-end code (Task22). It holds
only UI code; the back-end lives in the sibling repos, pulled in as Gradle **composite builds**
and referenced by coordinate (`org.splashform:<module>:<version>`, substituted with the real
projects at source level, whatever the version string):

* [`grammar-tools`](../grammar-tools): the shared grammars and `grammarUtils`;
* [`bmm-tools`](../bmm-tools): BMM models (`bmmModel`, `bmmParser`, `bmmPublish`), the
  terminology and units repositories (`terminology`), ...;
* [`amm-tools`](../amm-tools): archetypes (`ammModel`, `ammParser`, `ammUtils`,
  `adl14Converter`), and the `awb` command-line tool.

The dependency direction is grammar-tools → bmm-tools → amm-tools → splash-wb; none of the
back-end repos depends on this one, and none has Compose code.

Modules:

* `workbenchUi`: the UI components of the workbenches, not specific to BMM or archetypes
  (also `CentredText`, `ToggleChip`, and the sub-tabs `subTabs`/`SubTabbedPane`);
* `appUtils`: the application elements shared by the windows (Task22, Phase 2):
  `JsonConfigFile` (the base of the config files: lenient JSON, `global_logging_level`, unknown members
  kept, not overwritten if unreadable or changed by something else, atomic save) with
  `WindowConfig` and the `windows` member (`windowConfigs`, `windowConfigsJson`); `AppWindow` (a
  `PlacedWindow` showing a named resource, its `config()`) and `AppWindowFrame` (the frame of a
  main window: title by `windowTitle`, icon, placement, `OnWindowFocus`, `onShown`, menu bar,
  theme); `ToolWindowState` (open, brought to the front on reopening, `close` overridable),
  `RunnableToolState` (`progress`, `result`), `ToolWindow`, and the parts of tool windows
  (`SettingRow`, `Note`, `ProgressLine`, `ResultLines`); `ResourceSelector` (the drop down of the
  libraries or reference models, marking those shown in other windows); `Platform` (`appIcon`,
  `openInEditor`, `showInFileManager`, `chooseDirectory`, with the `xdg-open` and D-Bus fallbacks);
  `AppHost`/`WindowKind`/`SingleKindHost` (the host of the kinds of windows, see `app`),
  `MainWindowState` (the base of the state of a main window, `WorkbenchState` and `LibraryState`:
  its console, expanded and pinned, status, loading, and the confirmation asked),
  `MainWindowLayout` (tool bar, content over the console, status bar, confirmation dialog),
  `ConsoleMenuItems` (View > Console, Pin console),
  `AboutWindow`, `WorkbenchTheme` (Material 3, light or dark as the system; the scroll bars in its
  colours, by `LocalScrollbarStyle`), `StatusBar`, `Confirmation`/`ConfirmationDialog`,
  `MessageDialog`, `PRODUCT_NAME` ("SPLASH WorkBench"). The SPLASH logo is in its resources
  (`icons/app/splash-logo.png`);
* `bmmUi`: the BMM views shared by the workbenches (icons, class closure trees);
* `terminologyUi`: the views of the terminology and units repositories (of the Knowledge
  Resources window);
* `bmmWorkbench`: the Model windows (the BMM workbench), a library of the app (`WorkbenchApp`,
  `ModelWindows`);
* `awbGui`: the Library windows (the archetype workbench), a library of the app (`AwbApp`,
  `LibraryWindows`);
* `app`: the application, `org.splashform.wb` (Task22, Phase 3): `main` (`SplashWorkBench`), the
  host of the kinds of windows (`SplashWbApp`, an `AppHost`: one coroutine scope, one
  `compilerLock` for the BMM and archetype compilers, which share the reference models of
  `BmmEnv`; the window count over all kinds; exit, once each kind has had the user confirm
  dropping unsaved work), the single windows (`SingleWindow`: Home, the reference models,
  libraries and knowledge resources of the config, to open, each with an Open in file system
  button (its path as tooltip, `workbenchUi.TooltipBox`), the reference models and libraries also
  with a Forget button (`WorkbenchApp.forgetReferenceModel`, `AwbApp.forgetLibrary`: removed from
  the config once confirmed, their files unchanged; refused while a window shows them); its height
  fitted to its contents, within the screen (`HomeWindow.fitToContents`, through
  `PlacedWindow.onFramed`), the lists scrolling together beyond; and the Knowledge Resources window,
  `KnowledgeWindow`: the Terminology and Units trees of `terminologyUi` on the left, with their
  search, the resources in tabs on the right, the app-wide language, `SplashWbApp.language`), and
  its config `SplashWbConfig`: the config file of all the SPLASH tools,
  `~/.config/splash/splash-wb.cfg.json` (layout, and all its keys: `SplashConfig` of grammar-tools,
  which the config classes here refer to; also read by the
  command-line tools): the logging level, the
  `language` of the texts shown (e.g. of the terminologies), the single windows (`home_window`:
  `show_on_startup`, the opposite of the Home window's "Don't show again" checkbox, saved at once,
  and its placement; the single item of `knowledge`'s `windows`: open or not, placement;
  `SingleWindowSettings`), and a section (`ConfigSection` of `appUtils`) per kind (`WindowKind`):
  `WorkbenchConfig` for `WorkbenchApp` "Model" (`reference_models`, `current_reference_model`,
  and `reference_model_settings`: `windows`, `publishing_profiles`) and `AwbConfig` for `AwbApp`
  "Library" (`archetype_libraries`, `display_id_coding`, and `archetype_library_settings`: `windows`, `generation_settings`); the
  other members (`terminology`, `archetype_tools`, ...) kept as they are. Saving or
  reading a section saves or reads the whole file. Every
  main window has the shared File items (New Model window, New Library window, Knowledge
  Resources, Home), Exit, and the
  Window (the windows open) and Help (About, a window) menus; titles are
  `SPLASH WorkBench - <kind>: <resource>` (`windowTitle`). Closing the last window of the app ends
  it; the windows are opened again next time, and Home on every start unless its "Don't show
  again" is ticked (or if there are no other windows).
  Packaged by Compose `nativeDistributions` (`packageName` `splash-wb`).

The plan (Task22, `.claude/Task22.md`): one app, Splash-WB, with a window kind each for models,
archetype libraries and knowledge resources; its delivery is Task21
(amm-tools' `.claude/Task21.md`).

## Build Commands

```bash
./gradlew build                 # Build and test all modules (and the included builds they use)
./gradlew :app:run              # the SPLASH WorkBench
./gradlew :app:run --args="--cfg <config file>"
                                # with a config file other than ~/.config/splash/splash-wb.cfg.json
```

Compose needs Google's Maven repository (AndroidX dependencies), declared in `settings.gradle.kts`.
The JVM toolchain (17) and the common dependencies are set by `convention.build-convention`
(`buildSrc`), as in the sibling repos; this repo's version is `splashWbVersion` in
`gradle.properties`, with the sibling repos' versions (kept in sync by hand).

## BMM workbench (`bmmWorkbench`) and the shared UI modules

`bmmWorkbench` is the Model windows of the app, for browsing a BMM repository, one per window.
The UI components not specific to BMM (lazy `TreeView`/`TreeSource`, `TabbedPane`, `MiniTabs`,
`HorizontalSplitPane`, `TableView`, `CodeEditor` (with `CodePalette`, the colours of the kinds of token of the languages shown, e.g. BMML, cADL), `ConsoleFrame` (the one console of the windows: expandable, pinned under the panes or lying over them), Markdown, icons, the routing of
`Logger` to consoles, and `PlacedWindow` for windows placed and sized as saved) are in the
`workbenchUi` module (package `org.splashform.workbenchUi`), also used by the archetype
workbench (`awbGui`). A `TreeView` with `columns` is a
tree-table. The BMM views shared with `awbGui` (`BmmIcons` and the SVGs of BMM elements, and
`ClosureTreeSource`, the closure of a class under its properties, and `RmIcons`, the icons of the
classes of reference models, as published in their BMM repositories: SVGs named by class, in
`<repository>/resources/icons/light`, and `dark` for `_dark` variants; there are no RM-specific
icons in the tools; `bin/make_openehr_icons.py` redraws some of those of openEHR, and
`bin/icon_sheet.py` renders a sheet of icons to check them) are in the `bmmUi` module
(package `org.splashform.bmmUi`); `org.splashform.bmmWorkbench`
holds the rest of the BMM-specific parts. The left panel of a Model window is the tree of the
models. A value constraint of a feature type (`«openehr.setting»`) that refers to a value set (or
code set) of the terminologies is a link showing it in the app's Knowledge Resources window
(`ClassActions.valueConstraintAction`, through `AppHost.knowledgeLink`).
Compose needs Google's Maven repository (AndroidX dependencies), declared in `settings.gradle.kts`.

## terminologyUi — views of the knowledge resources
Package: `org.splashform.terminologyUi` 

The views of the terminology and units repositories (`terminology` module, from `TerminologyEnv`),
of the app's Knowledge Resources window (Task20 of amm-tools, then Task22 Phase 4): a
`KnowledgeState` (one, of that window: the repositories, read again by `reload`, from the trees' context
menu; the trees' states; the row to show in each resource, `focus`); `KnowledgePane`, the tree of a
`KnowledgeKind` (Terminology: Code systems, then every issuer, empty ones too, with its number of
resources, `openehr (21)`, and its Code sets, Terminology and Value sets, those it has; Units:
Property-units) under the workbench's tabs, with a search
(`KnowledgeSearch`: code systems, aliases, codes, concepts, value sets, properties, units); and the
views of the `KnowledgeResource`s in the workbench's tabs (`knowledgeTab`, `KnowledgeView`: tables
of the code systems and aliases, codes, concepts with their rubrics in one language (the
workbench's, else `en`) and value sets, value set members; the properties as a flat tree-table,
each expandable to its units), the row found by a search highlighted (`TableView.highlighted`).
Icons in `icons/knowledge` (the `T` of the terminologies, the `U` of the units, ...).

## Archetype workbench (`awbGui`)

`awbGui`: the Library windows of the app (the archetype workbench), browsing archetype
libraries, one per window.
Its library tree has a tab each for the archetypes and the templates and overlays (each under
the archetype it specialises, those archetypes shown too), by RM class or by file (`LibraryTreeSource`, `LibraryArtefactKind`); its console is pinned
under the panes by default, or can lie over them.
The ADL texts shown (source, flat and OPT in ADL, `definition.cdl`) have their definition
sections (cADL) coloured, by the compiler's cADL lexer (`adlLanguage.Cadl2Tokenizer`, finding the
sections with `Adl2Lexer`), in the colours of the BMM workbench (`workbenchUi.CodePalette`).
Its Tools menu has a dialog each (Task015) to export a library (`gen/`), write its reports
(`reports/`), and its knowledge graph and IKM ontologies (`kg/`), each a grid of the outputs
to tick (`ExportOutput`, `ReportOutput`); the settings, the same for all libraries, are kept in
the `generation_settings` member of the config file's `archetype_library_settings` (`OutputSettings`), saved on each run. Only the files of
the outputs ticked are written afresh. (`awb` itself does not use these settings yet.)
Tools > ADL 1.4 conversion..., shown only for a library with an `adl14/` directory, opens a
window to run the ADL 1.4 converter (`Adl14ToolState`; options: convert the `.oet` templates,
convert the `.t.json` templates, open the library again and compile it), with its progress and result; the logs of the conversion
replace those of the last one in `logs/` (see the ADL 1.4 converter below).
Tools > TODO/FIXME... opens a window, kept on top, of the TODOs and FIXMEs of the library's
artefacts, found in their shredded forms (`amm2Materializer.ShreddedTodoFinder`: the texts that
can be translated, through the `todos` of the section DTOs, and the comments of
`definition.cdl`), scanned again as their files change; a click on a location opens its page
(the definition source at its line, the description, terminology or annotations).
File > Add library... (also a button under the list of libraries, when none is shown) adds a
library directory the user chooses to the config, named by its key, if
`ArchetypeLibraries.validCandidateLibrary` and not in the config already (`AwbApp.addLibrary`,
else a dialog says why), saves the config, and opens the library.
The definition tree shows removed nodes (objects with `occurrences matches {0}`, common in flat
templates, and attributes with `existence matches {0}`), with their subtrees, unless hidden by
its "Hide removed" toggle. Flat forms keep removed nodes, with their subtrees (the flattener
marks a node prohibited by its own id rather than deleting it, and keeps the objects of a
prohibited attribute); OPTs have none (`OperationalTemplateBuilder` removes them, and the
attributes left with no objects), so the OPT tab's tree has no Show/Hide removed toggle. The key
of the colours of the specialisation statuses (added, redefined, inherited, RM) is at the right
end of the tree's tool bar.
The default value of an object (`.default matches {...}`) is a `.default` node after its
attributes, expanding to its attributes and values, with icons of their own (`icons/am`:
`default_block-*`, `c_attribute-default`, `c_complex_object-default-*`,
`c_primitive_object-default-*`: hollow, with `=`), its labels and values in yellow; primitive
defaults (`; = value`) show, in yellow, in the
constraint column. The OPT tab's first sub-tab, Tree, shows the OPT as the definition tree, with
the texts of the codes of included archetypes from their component terminologies.
A `use_archetype` node of the definition tree has a context menu item Show in library tree,
selecting the archetype, template or overlay it refers to in the library tree.
Show in RM, in the context menu of an RM class node of the library tree and of an object node of
the definition tree (Definition and OPT tabs; its RM type, without generic parameters, if a class
of the archetype's RM), shows the class in a Model window (`AppHost.showRmClass`, by model id and
class name): that showing the reference model holding the model (the BMM repository of `BmmEnv`
whose models include it), brought to the front, else a new one, the class selected once loaded
(`WorkbenchApp.showClass`, `WorkbenchState.selectModelClass`).
The Id-coding button (top right, by Language) shows all codes (definition tree, terminology,
paths, flat/OPT/definition source texts) in ADL 2 coding or ADL 1.4 coding (`CodeDisplay`: the
ADL 1.4 codes recorded by the shredder, else `Adl2TermCodeTools.adl2CodeToAdl14Code`), in all
windows, kept in the config file (`display_id_coding`).
Its menus are File, View, Library, Tools, then the app's Window and Help. The tabs of an artefact's page have
icons (`icons/tabs`, some derived from the openEHR BMM icons, see its `NOTICE.txt`); those of
Validity and Conversion are red or yellow when their messages have errors or warnings; a tab with
no content for the artefact (no slots, annotations, compiler or conversion messages; the
description and source of a template overlay) has its icon in grey (`*-empty`), else blue.
Tools > ADL 1.4 codes... opens a window, kept on top, of the ADL 2 codes of the artefact selected
with their ADL 1.4 codes (from the shredder's code map), following the selection
(`Adl14CodesToolState`).
The knowledge resources (terminologies, units) are in the app's Knowledge Resources window, not
in the Library windows; their Language selector is the language of the archetypes shown, in each
window.
File > Settings... (in every window, `SettingsItem`, `AppHost.editConfig`) opens the config
file in the editor of the platform; it is read again when any window is next focused
(`AppHost.reloadConfig`: the app's settings, then each kind's section).
Compose needs Google's Maven repository (AndroidX dependencies), declared in `settings.gradle.kts`.
