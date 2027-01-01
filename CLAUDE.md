# JTests — orientation for Claude

The documentation is `README.md` (what JTests is for, a quick start), `doc/USER-MANUAL.md` (what to do, task by
task, for a user), `doc/USER-GUIDE.md` (the reference: each mode and view, the workspace, export and import), `doc/BUILDING.md` (build, externals, packaging) and `doc/ARCHITECTURE.md` (modules, API,
where a feature goes). This project is built on JToolsFramework 1.8.0 (https://github.com/j4ckk0/JToolsFramework): its
`doc/CONCEPTS.md` holds the conventions every project on it keeps.

## What it is

A local web application: a Java 25 server (JToolsFramework's `WebServer`, the JDK's own HttpServer) holds the whole
business; an Angular page is its view only. It serves `http://127.0.0.1:8096/`, opens the browser, and stops
15 s after its last page is closed (`--keep-alive` or `--no-browser` keep it running).

## Where things are

| Module | Key files |
|---|---|
| `core/` the business, pure Java | `JTests.java` (the one entry point: Build goes through it), `ModelChoice` (the model chosen), `OwnAddress` (JTests never acts on its own page), `LoginLimit` (a site that answers a login with 429: when it is tried again, the same for the saved tests, a demo, the monkey test, a site's analysis, Build and the building of its proposed tests), `Said` (what the chat says: a key of `said.properties` / `said_fr.properties` and its values, written in the page's language by the API; checked by `SaidTextsTest`); `build/` (Build: `BuildSession` (`FailingChecks`: the checks kept that do not hold), `Conversation` (its chat's messages in order, `WaitingMessages`; `ChangeHistory`: undo, redo; `EditReader`: an edit the model reads), `TestBuilder` (steered by `StepOutcome`), `StepAsker` (its answers judged by `AnswerCheck`), `CommandCheck` (an edit checked against the test), `QuestionAnswerer` (the chat's "Ask a question": answered from the page open, the site's map and `doc/USER-GUIDE.md`, bundled by core's pom; `prompt/Passages`, `prompt/QuestionPrompt`), `chat/` (reading what a message asks: `ChatCommand`, read by `ChatReader`, step numbers said in words by `SpokenNumbers`; `ChangeOrAdd`, `StepNumbering`, `StepWords`, `EditKind`; `EditAnswer`: a change the model read, said back, done on a yes; what users say, and where it should go: `chat-corpus.tsv`, checked by `ChatCorpusTest`), `SiteConnection`, `TestDraft` (the test being edited), `DemoControl` (`Demo`, `DemoPlayer`, `DemoFilming`: the demo filmed, its movie written into the exports folder)), `movie/` (`Film`, `GifWriter`, `Ffmpeg`: the user's own, never carried; `FfmpegChoice`: the one chosen, else the one downloaded on the user's request (`FfmpegRelease`, pinned, SHA-256 checked), else the PATH's; `MovieFolder`: the movies in the exports folder, listed, deleted, converted), `workbench/` (`Sites`, `TestLibrary`, `RunScheduler` (`RunEvidence`: a failed test's trace and browser log, scrubbed once the run ends), `TestTransfer` (export and import: `TransferFile`, `JavaBuildProject`, `PlaywrightProject`, `RunnableSuite`), the workspace's files and records), `plan/` (`TestPlan`, `PlanStep`, `PlanEdit`: a test's plan and its edits), `variant/` (the monkey test: `Variant`, `LimitValues`, `LimitVariants`, `RouteVariants` (a link's page by its address, a form sent with Enter), `VariantPlayer` (the base then each variant out of sight; `wander`: random clicks until an error), `Variants` (one play per site, once the site lets its variants send its forms; a variant kept as a test)), `document/` (a suite from a document: `DocumentText` (text, Markdown, HTML; `OfficeText`: .docx, .odt with the JDK;
`PdfText`: PDF with Apache PDFBox), `Documents` (read in parts by the model, `prompt/ProposalPrompt`; proposals chosen, built in Build, put in the document's suite as saved)), `proposal/` (`ProposedTests`: the tests a site's map suggests (`sitemap/MapTests`), chosen, built without a model by `build/MapTestBuilder`, in a suite of their own), `certificate/` (`TrustedCertificates`: the certificates trusted beyond the Java runtime's, in `~/.jtests/certificates` — a server's own, bound to its host and port, accepted as it is; an authority imported, checked as usual —, read at each handshake by the models' clients; `ServerProbe`: a server's certificates read by a handshake alone, nothing sent), `integrated/` (a model downloaded from its authors (`ModelDownload`), llama.cpp's release archive, a .gguf or a model pack imported, the models listed), `sitemap/` (a site's map: `SiteMapper` follows its links out of sight and opens its menus and tabs, `SiteMaps` runs it and learns what Build's steps show (`build/MapLearner`), `site.md` keeps it with the user's notes), `step/`, `prompt/`, `script/` (the JUnit test and suite writers, `PlaywrightSpecWriter`: a plan as a Playwright Test spec in TypeScript, `TestEnvironment`), `port/` (doc/ARCHITECTURE.md) |
| `browser/` Playwright | `PlaywrightBrowser.java` (one owner thread), `SiteExplorer` (the map's moves on a page), `LoginFormFiller`, `StepHighlighter`, `DemoPointer`, `ShowingRecorder` ("Let me show you": the user's actions in the window, told to core as `Browser.Shown`; core's `ShownSteps` makes them steps), `ElementLister`, `PageOutliner`, `DomReader`, `FieldReader` (a field's limits), `ReactionWatcher` (how a page took a step), `TraceViewerServer` (Playwright's Trace Viewer for a failed test's trace, on an origin of its own), `PlaywrightInstallation` (Node.js, browsers, which browser), `InstalledBrowsers` |
| `model/` | `EmbeddedModel` (llama.cpp + a GGUF model: a model pack imported into `~/.jtests/llm/`, or a 1.2.0 with-model distribution's `llm/`), `OpenAiCompatibleModel` (Ollama, servers), `ClaudeModel` (Anthropic Java SDK), `ModelProviders` |
| `runner/` JUnit | `JUnitTestExecutor` (javac, a JVM per run), `JUnitChildRunner` (that JVM's main), `ConsoleRunner` (a ready-to-run suite's main) |
| `api/` | `JTestsApi.java` (`endpoints(server, application)`; `TEXTS`: the page's words, `texts.properties` and `texts_fr.properties`, keys shown `{{ 'key' \| t }}`, checked by `PageTextsTest`), `BuildApi` (Build, routes `/api/chat/*`), `WorkbenchApi` (sites, tests, suites, their export and import, runs), `DemosApi` (the demos' movies), `FfmpegApi` (the FFmpeg of Demos), `VariantsApi` (a test's variants), `DocumentsApi` (the suites from documents), `ProposedApi` (the tests proposed from a site's map), `CertificatesApi` (the certificates trusted) |
| `frontend/` Angular, signals, standalone, zoneless | `src/app/api.service.ts` (TS mirror of the API), `app.ts`, `app.routes.ts`, ; `@jtools/web` is unpacked in `target/jtools-web` |
| `frontend/src/app/` | the views `build/`, `tests/`, `suites/`, `documents/` (the documents read, and a document's proposed tests), `runs/`, `demos/`, `sites/`, `model/` (with `certificate-dialog.ts`, `certificates-panel.ts`) — Tests, Suites, Documents, Sites, Runs and Demos each a list (`ListDetail`, `ListPanel`) beside the item chosen, a child route (`/tests/:name`, `/suites/:name`, `/documents/:name`, `/sites/:id`, `/runs/:id`, `/demos/:name/:format`; `new` for a creation); `transfer/` (File ▸ Export tests… and Import tests…: their dialogs); `shared/` (work bar, code view, `Dialog`, `DialogsService`: the dialog open over the page, `DeleteButton`: Delete asked again in the page, `CheckedItems`: the rows checked in a list, its "all" box (`CheckAll`)
and their delete one after the other, `NameField`: a new name the server checks, `CallStatus`, `FfmpegPanel`: FFmpeg's state, download and choice, in Demos; `file-size.ts`: a size as a person reads it); `site-selection.service.ts`, `model-state.service.ts` |
| `app/` | `Launcher.java` (a `WebApp` with the API's endpoints; `--browser`, `--headless`, `--workspace`), `Commands` (`run`, `demo`, `movie` from the terminal, without the page), `ProgramFiles` (what a ready-to-run suite carries of the program) |

## Commands

```bash
scripts/linux/setup.sh [--force] [--model]  # external/: JDK 25, Maven, Node 24, jmods, Playwright's driver + Chromium,
                                     # dist/ (each platform's Node.js; --model: llama.cpp + Qwen3-1.7B, for the model packs)
scripts/linux/build.sh [-DskipTests] # clean build, every test (JUnit + vitest)
scripts/linux/ci.sh                  # quiet, npm ci; the pre-push hook runs it
scripts/linux/run.sh [--rebuild] [--port N] [--no-browser] [--keep-alive]
scripts/linux/stop.sh [--port N]
scripts/linux/fixture.local.sh [--port N]  # the tests' fake shop on its own, 127.0.0.1:18080 (doc/PRACTICE-SITES.md)
scripts/linux/package.sh [--with-model]  # releases/jtests-<version>-{linux.tar.gz,windows.zip}; --with-model also
                                     # the model packs -model-qwen3-1.7b-{linux.tar.gz,windows.zip}; built on Linux
```

## Conventions

- **The page decides nothing**: business goes in `core`, `api` only translates, the page only shows.
- **The scripts, `.githooks/` and `.gitattributes` are the devkit's**: never edited here — `scripts/linux/jtools sync`
  refreshes them at the `JTOOLS_VERSION` of `jtools.conf`. Project-only extras go in `scripts/linux/*.local.sh`.
- **Versions** are set once: the program's in the root `pom.xml` (`<revision>`, `jtools.app.windowsVersion`), the
  framework's as the parent's version, the externals' in `externals.conf`.
- **Port** 8096: `Launcher.DEFAULT_PORT`, `jtools.app.port`, `frontend/proxy.conf.json` (LauncherTest checks).
- **Style**: comments and docs in plain explanatory prose stating intent. Commit messages: a feature title in plain
  English.
- **The model's answers are data, never code**: a step comes from the closed set `StepAction`, is checked by
  `StepParser` and `AnswerCheck`, and the test is written by `JUnitTestWriter` — never compile or run model output.
- **A test Build wrote has a plan** (`tests/<Name>.json`: its steps, each with its expected result; `PlanJson`):
  its `.java` is written from it (one ordered JUnit test per step: opening the site step 1, the login step 2), Demo
  plays it, Build and its page edit it. The `.java` is what runs; once edited by hand (its hash differs), the plan no longer describes it and Demo and
  plan editing refuse it. A plan read from disk goes through `StepParser` again: a file is not trusted more than a
  model. Names are Java class names (`JavaNames`), checked by `Workspace` before they become paths. Tests use a
  temporary workspace; trials `--workspace`, `--log-file` and `-Djtests.model.preferences` in the scratchpad.
- **JUnit is the program's** (compile scope in `runner` and `app`; the app's shade merges `META-INF/services`): the
  saved tests are compiled with `jdk.compiler`, which the distributions' runtime carries.
- **Credentials and API keys** are never logged, stored, put in a prompt or a test, nor answered by the API: a site's
  login is in `Sites`' memory; `Credentials.scrub` every text that leaves the guided browser or a run (results,
  output, run files, a site's map); prompts and answers are not logged; a run's JVM loses the ANTHROPIC_ variables. A
  picture of the page cannot be scrubbed: a screenshot a model analyses shows the username when the page does — never
  the password, which the page masks.
- **Playwright** belongs to the thread that made it: every call goes through `PlaywrightBrowser.onOwner`. Its version
  is said twice — the pom's `playwright.version`, `externals.conf`'s `PLAYWRIGHT_DRIVER` (PlaywrightVersionTest).
  Its driver runs with `external/node`, its Chromium in `external/playwright/browsers` (`setup.local.sh` / `.bat`);
  in a distribution, with `node/` beside the jar and the installed Chrome or Edge — never a Chromium of ours
  (Google's Chrome for Testing: not redistributable). What a distribution carries: doc/COMPONENTS.md, NOTICE.
- **Third parties**: a new library, font, image or service goes in NOTICE and README ("Third-party software and trademarks") with
  its source and licence before it is used.
- `tmp/` is gitignored scratch space. Test servers use port 0 or 18000+; the browser tests run Chromium headless.
