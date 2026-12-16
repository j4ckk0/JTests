# JTests — architecture

```
 browser                               the program (one JVM)
 ┌──────────────────────┐   HTTP     ┌──────────────────────────────────────────────────────┐
 │ Angular page (view)  │ ─────────▶ │ WebServer ── /api/* ──▶ api ──▶ core                 │
 │  ApiService          │   JSON     │    │                 (translation) (business)       │
 │  @jtools/web         │ ─ alive ─▶ │    └─ PageWatch: no page left → stop                │
 └──────────────────────┘ ◀─ page ─  │    └─ static/ (the frontend's jar) → the page       │
                                     └──────────────────────────────────────────────────────┘
```

**The rule**: every decision is the server's. The page holds no business — no rule, no computation, no state
beyond what it displays; it asks `api/…` and shows the answer. A rule found in the page, or in `api`, belongs in
`core`. That keeps the business testable without HTTP nor a browser, and usable from any other Java program.

## The modules

Dependencies point one way: `app` → `api`, `browser`, `model`, `runner` → `core`. `core` names what it needs from a
browser, a model and a test runner as interfaces (`core/port/`); the other modules implement them; `app` wires them.

| Module | Package | What it is |
|---|---|---|
| `core` | `org.jtools.jtests.core` | `JTests`, the one entry point: the model chosen, Build, the workbench, and what joins them (Build opened on a site with its login, its test saved as a test of it); `ModelChoice` (the language model chosen: its settings kept, its API key in memory only, a site's login refused as either; an integrated model chosen by its file's name, and removed through it, so that a removed model is no longer the one chosen); `OwnAddress` (the page's own address, told by its server's port: JTests never builds, shows, runs nor maps its own page); `Credentials`, in memory, scrubbed from every text; `WebAddress` (a site's address, and the origin a guide stays on); `Versions` (JTests' version, and JUnit's and Playwright's, which the saved tests compile against: `versions.properties`, written by the build); `StoppableWork` (a job that can be stopped, its wait interrupted at once: Build's builder, a site's analysis); `Platform` (the platforms JTests is made for), `ThisComputer` (a host that is this computer: localhost, ::1, 127.x.x.x), `FailureSummary` (why a test failed, in brief, for the console, Build and a run), `OneLine` and `IndentedJson` (text and JSON as JTests' files write them) |
| | `….core.build` | `BuildSession` — the page's **Build** (the API's routes are `/api/chat/*`), under one lock: the test worked on, its state for the page (`BuildState`) and conversation (`ChatLog`, its lines `ChatEntry`); `Conversation` (the chat's messages taken in order: a change of the steps done at once, else the builder set to work on a thread of its own, a message sent meanwhile enqueued; each order that changed the test kept in `ChangeHistory`, its plan before and after, for "undo" and "redo" — forgotten once the test changed elsewhere; Stop; a message stopped for want of the site's login, `LoginMissingException`, said again once it is given); in `build.chat`, the reading of a message: `ChatCommand` (what a message asks, read without a model by `ChatReader`: a change of the steps — steps removed ("remove steps 5 to 8", "the last 2 steps", "everything after step 5"), moved ("steps 5 to 7 after step 2", "to the start"), swapped, renamed, or changed and inserted in words, which the builder does ("after step 3: open the cart": `TestBuilder.insertSteps`), a step's check found again ("step 4 should check: …": `TestBuilder.expectAt`, the step done again by `BuildSession.cutForCheck`) or dropped, steps duplicated (`TestBuilder.duplicate`, the test played again after), a value replaced everywhere (`TestBuilder.replaceValue`: each step read again as a stored one, never the site's login), several checks or changes the model read in one sentence (`ChatCommand.Several`, `TestBuilder.several`: checks alone found in one play of the test, `BuildSession.advanceForCheck` playing on from one step checked to the next) —, the steps said ("show the steps", "what does step 4 do?"), or steps to add, one per line — a sentence that may be either, words that place or replace a step's (`ChangeOrAdd`), asked about first; a "please" around it taken off; a change of the steps it cannot read, `Unclear` — an edit verb and the steps named, or a change worded otherwise (`EDIT_PHRASE`: "the borrow step should…", "no need to check…") —, never asked of the model as steps to add: a step it names by words that name it alone — "the payment step", "after the borrowing" — is named by its number first (`StepNumbering.numbered`; a check no longer wanted, "ne vérifie plus la page du livre", the chat's form for dropping it), and the chat's own reading of the sentence so numbered said back, else the model reads it as one edit of a closed set (`prompt.EditPrompt`), checked against the test (`EditAnswer`: the chat's own command, on steps the test has), said back — doubted when a step it names has none of the user's words while another has some, or a step is put on the other side of the one the sentence names (`StepWords`, no model, the words tests use most in French and in English alike), or when it is another kind of edit than the sentence's verb asks (`EditKind`) — and done only on `Yes` — dropped on `No`, any other message, or a test changed since —, else answered with the forms it reads; the page's step buttons send its records, each said in the chat as the words it stands for); `TestBuilder` (the steps a message asks for found by the model and added, the test's steps played again first, said in the chat as it goes; `Stop` interrupts its wait), its step loop steered by the `StepOutcome` each of the session's moves returns (an action or a check on offer, a step added, a check held or not, the request fulfilled) rather than by the page's state; `StepAsker` (the model's answer for one step, checked: a `NextStep`); `SiteConnection` (the browser, out of sight or in a window, its `Connection`, the login, the origin), `MapLearner` (what a step shows of the site — the page it reaches, the button that led there — added to its map through `BuildMaps`), `TestDraft` (the test being edited: the plan's steps, the step on offer, the expected result awaited); `DemoControl` (the demo's Next, Play all, Pause and Stop, under the session's lock, its window brought to the front), with `Demo` (the test shown in a window from its start) and `DemoPlayer` (the demo played to its end, a pause before each step, on a thread of its own) and `DemoMovie` (the demo filmed from its start when asked, its movie written into the exports folder once it ends, on a thread of its own); `CommandCheck` (an edit checked against the test as it is: the steps it names, why it cannot be done, its line said back for a yes) |
| | `….core.workbench` | `Workbench`, which holds `Sites` (the sites, their logins in memory), `TestLibrary` (tests and suites; a plan read on the site's address as it is now, and `bringUpToDate`: before a run, a file JTests wrote and nobody edited written again from its plan when that plan, there, no longer writes it as it is) and `RunScheduler` (runs, one at a time, at the site's address now), `TestTransfer` (a site's tests and suites exported — a JTests file, `TransferFile`: plans, and the Java of the tests written or edited by hand, never a login; or a Maven or Gradle project, `JavaBuildProject`, its tests brought up to date first; or a Playwright Test project in TypeScript, `PlaywrightProject`, each test's spec written from its plan by `script.PlaywrightSpecWriter` — refused, naming them, for tests without a plan that says what they do; or a ready-to-run suite, `RunnableSuite`: the tests compiled, with the runtime, Node.js, jar and licences `RunnableParts` names, and a launcher, written as `ArchiveOut` streams it — a tar.gz keeping the executables' mode, or a zip — into `Workspace.exportsFolder()`, after `RunnableSuite.check` has refused a part missing or without its licence — and a JTests file imported after a preview: one decision for both, the plans read as a model's answer is and written by JTests for the site's address, Java written by hand only when the user trusts the file, a name replaced or kept as chosen, a suite once all its tests are the site's), and the `OwnAddress` that `Sites.save` and `RunScheduler.start` refuse; `Workspace` (the files, and the records it keeps: `TestRecord` with its plan in `PlanJson`, `TestSuite`, `RunRecord` in `RunJson`, a run's screenshots); `TestRun` (a run as it goes), `RunStatus`, `RunReport` (a run's Markdown bug report), `Site`, `SavedTest` |
| | `….core.step` | a step: `BrowserStep`, `StepAction` (the closed set, its checks), `Target` (how an element is found), `StepParser` (a model's answer, or a stored step, read and checked: the answer's first JSON object, whole, what follows it left aside), `StepJson` (a step in that very shape), `ValueReplacement` (a value replaced throughout a test: whole words, never inside a stand-in for the login) |
| | `….core.prompt` | what a model is asked: `StepPrompt` (the next step), `ElementMatches` (the page's elements that match the request, put first), `PageChanges` (what the last step changed), `SiteMapPrompt` (the site map's part for a step), `PagePrompt` (a screenshot or the DOM analysed) |
| | `….core.sitemap` | a site's map: `SiteMapper` (its pages found by their links, out of sight — its menus, tabs and lists opened for theirs; its forms filled, `FormValues`, and their buttons pressed for the sub-forms and pages they show, never the one that sends them nor a way out; once logged in, the browser sends nothing but reads, `Browser.onlyRead`), `OutlineReading` (what the map keeps of a page a browser outlined: scrubbed of the login, its forms with their fields), `SiteMaps` (an analysis per site on a thread of its own, then the pages named by the model, `PageNamesPrompt` asking what each is for and is called; `learn`, what Build's steps show; each change of `site.md` under the site's lock), `SiteMap` (its pages, forms and links — a button a test used among them —, what most pages show, the way from page to page), `PageKey` (a page's key: its path, its route `#/…`, "…" for an id, "?…" for any query; a family of numbered pages), `SiteMapMarkdown` (`site.md`, the user's notes kept) |
| | `….core.plan` | `TestPlan` (a test Build made: its steps from the login, step 1, on, and the rule that numbers them; `rebasedOn`, the plan on the site at another address, its navigates at their paths there, and `answeredOn`, on the origin the site answers on once redirected), `PlanStep` (a plan's step: an action and its expected result), `PlanEdit` (a step as the user edited it; `TestPlan.edited` applies the edits); `PlanEdits` (steps renamed, moved, swapped: a new list each) |
| | `….core.script` | `JUnitTestWriter` (a plan as a JUnit 5 class of one ordered test per step: the site at `JTESTS_SITE_URL`, else the address the test was made with, and each navigate on its origin as a path there, `onTheSite("/orders")`), `TestEnvironment` (the variables a saved test reads, and a run's environment: the site's address as `Sites` has it, its login, how to run), `SuiteWriter` (a JUnit Platform suite), `JavaNames` (the names allowed) |
| | `….core.movie` | a demo's movie: `Film` (the frames the browser painted, kept in a temporary folder until the movie is written, 20 minutes at most), `GifWriter` (an animated GIF, with the runtime's ImageIO), `Ffmpeg` (the FFmpeg of the user's `PATH`, never carried: asked which of MP4 and WebM its build writes, passed the frames on its standard input, no codec asked), `MovieFormat` |
| | `….core.integrated` | the integrated models, which JTests runs itself with llama.cpp: `IntegratedModels` (where they are — JTests' data folder, `Workspace.llmFolder()`, `~/.jtests/llm`, and a 1.2.0 with-model distribution's `llm/` beside the jar —, llama.cpp's server found there, the models listed (as the port's `IntegratedModel`), one resolved by name, an imported one removed, its server stopped first), `ModelInstall` (an import from a file's path on this computer, on a thread of its own, its `State` polled, Cancel; a GGUF checked to be one, copied as a `.part` file renamed once whole), `PackImport` (a model pack unpacked into a staging folder of the data folder, each file hashed, checked whole against its manifest, then moved into place, the previous pack's llama.cpp replaced; or llama.cpp's release archive, checked whole against its release's sum, its server's files only unpacked, the licences JTests carries added, its manifest written), `ModelDownload` (a model downloaded from its authors on the user's request: llama.cpp's archive from its GitHub release, Qwen3-1.7B and its licence from Hugging Face at a pinned revision, over HTTPS, each checked against its SHA-256; the same job as an import, `ModelInstall.startDownload`), `LlamaCppRelease` (the llama.cpp build JTests installs, b10896: each platform's archive, its SHA-256 as the release publishes it, the files its server needs, the licences carried in `llama.cpp/` among core's resources), `ModelPack` (a pack's manifest, `jtests-model-pack.json`: platform, model — none for llama.cpp alone —, llama.cpp's build, licences, each file's SHA-256 and the links; every path checked), `ModelPackBuild` (the build's: each platform's manifest, the model checked against `MODEL_SHA256`), `ArchiveIn` (a tar.gz or a zip read as it streams: files, folders, symbolic links, pax names), `ImportableFiles` (the folders and importable files of a folder, for the import's chooser) |
| | `….core.port` | `Browser`, `Browsers` (opens one: the browser module's, given by the program), `LanguageModel`, `LanguageModels` (with `integrated(server, model)`, the integrated model, and `stopIntegrated()`), `IntegratedModel` (a model JTests runs itself, as `integrated` lists it), `ModelRequest`, `ModelSettings`, `ModelSettingsStore`, `TestExecutor` |
| `browser` | `org.jtools.jtests.browser` | `PlaywrightBrowser` (every call on the one thread that owns Playwright; a demo filmed with Playwright's screencast, no FFmpeg), `SiteExplorer` (how a site's analysis moves about a page, and the writes it stops), `Settling` (a page waited for until it has settled), `LoginFormFiller`, `StepHighlighter`, `DemoPointer` (the demo's drawn pointer), `ShowingRecorder` (the recording, its queue and its pump on the browser's thread, and the page script that tells what the user does while
showing the test what to do: facts, its targets checked unique in the page, a password's value never sent),
`ElementLister` (the elements a step can act on), `PageOutliner` (what a site map keeps of a page), `DomReader`, `PlaywrightInstallation` (Node.js, browsers, and which browser to drive), `InstalledBrowsers` (where Chrome and Edge are looked for); its test-jar: `FixtureApplication`, the runner's tests' too |
| `model` | `org.jtools.jtests.model` | `EmbeddedModel` (llama.cpp's llama-server running a GGUF model, as `IntegratedModels` found them, started on 127.0.0.1 at the first question; one at a time, `ModelProviders` stopping it for another model or before its files change), `OpenAiCompatibleModel` (Ollama, vLLM… — the JDK's HttpClient), `ClaudeModel` (Anthropic's Java SDK), `ModelProviders` |
| `runner` | `org.jtools.jtests.runner` | `JUnitTestExecutor` (javac, then a JVM of its own, killed with what it started), `JUnitChildRunner` (that JVM's main: the JUnit Platform, each result told as a line), `ConsoleRunner` (a ready-to-run suite's main: its `run.properties`' classes on the JUnit Platform, each step told on the console as it ends — `✓ 3. …`, `✗ 5. … — why` —, the totals, `RunReport`'s report in `JTESTS_REPORT_DIR`, the login scrubbed; exits 0 when every test passed, 1 otherwise); `JUnitResults` (a run's results told the same way in both mains), `ChildReport` (the line a run's JVM tells the executor) |
| `api` | `org.jtools.jtests.api` | `JTestsApi` (the model, and the others registered; `TEXTS`, the page's texts in English and French — `texts.properties`, `texts_fr.properties` —, which the framework sends the page), `BuildApi` (Build), `WorkbenchApi` (sites, tests, suites, runs), `ApiSteps` (a step as both answer it) |
| `frontend` | — (Angular) | the page: `build/`, `tests/`, `suites/`, `runs/`, `sites/` — Tests, Suites, Sites and Runs each a list (`ListDetail`, `ListPanel`) beside the item chosen, a child route (`/tests/:name`, `/suites/:name`, `/sites/:id`, `/sites/:id/map`, `/runs/:id`; `new` for a creation), which the list outlives —, `model/` (the integrated models' panel, `IntegratedModelsPanel`: the models, *Use it*, *Delete*; `IntegratedModelsService`, the integrated models and an import followed whatever view is shown; its dialog), `transfer/` (File ▸ Export tests… and Import tests…: the export dialog, the import's dialog and panel), `shared/` (the work bar, the code view, `status-texts.ts` (each place's words for a result and a run's status), `poll.ts` (a state under way read again), the dialog, `DialogsService`: the dialog open, what the view shown has chosen; `DeleteButton`, Delete asked again in the page; `NameField`, a new test's or suite's name as the server checks it; `CallStatus`; `TextCountPipe`, `| tn`, a count's text; `TextTitleStrategy`, the routes' titles as keys; `LocalTime`, a time in the page's language); `SiteSelectionService` (the sites, the one worked on), `ModelStateService` (the model chosen); every word shown is a key of the page's texts, `{{ 'key' \| t }}` |
| `app` | `org.jtools.jtests.app` | the program: `Launcher`, a `WebApp` serving the API; `PreferencesModelSettingsStore`; `ProgramFiles` (the parts a ready-to-run suite carries: beside a distribution's jar, or where a source build puts them) |

**The model's words are data, never code.** A model answers one step as JSON; `StepParser` accepts only the closed
set, `StepAsker` only an element the page has once and a URL of the site's origin (and, against a complete site map,
a page it knows); the test is written by
`JUnitTestWriter`, every text quoted as a Java literal. The page under guide is untrusted too: its text may hold
words meant to steer the model, which the prompts mark as data. **A saved test's `.java` is the test**: what is shown,
what runs; a suite's is written from its list.

What is not here is JToolsFramework's: `WebServer` (the endpoints, the page, the presence, the Host and Origin checks),
`Exchange` (what an endpoint reads of a request), `PageWatch` (the stop once the last page has gone), `WebApp` (the command
line, the Settings menu's port, the `.ini`, the log, the browser, and the endpoints `/api/settings`, `/api/about`,
`/api/quit`, `/api/log/open`), `@jtools/web` (the page's presence, the server's errors, the menu bar and its endpoints), the build (`jtools-parent`:
the page, the program's jar, the jlink distributions) and the scripts. Its `doc/CONCEPTS.md` says the conventions.

## The API

Each step of Build's state carries `shown`, the step as a person reads it. The `/delete`, `/cancel` and
`/sites/delete` endpoints answer `{ok: true}`. A refusal is `{"error"}` with 409 (not now: not connected, no model, a name taken, a run under way…) or 400
(malformed); a Build call refused for want of the site's login (`LoginMissingException`) is `{"error", "needsLogin": true}`,
for the page to offer to give it (`ViewCall.needsLogin`). A site is named by `?site=` or the body's `site`. The page reads
what it acts on from fields, never from the server's sentences.

| Endpoint | Body | core |
|---|---|---|
| `GET`/`POST /api/model` | `{provider: none\|embedded\|ollama\|openai-compatible\|claude, url, model, apiKey}` | `JTests.modelChoice()`: `modelSettings()`, `useModel(…)`: `{provider, url, model, remote, apiKeySet, ready, embedded, ollamaUrl, claudeModel}`; for `embedded`, `model` is an integrated model's file name (empty: the first one there), and `embedded` says one can run |
| `GET /api/model/integrated`, `POST /api/model/integrated/remove` | `{name}` | `modelChoice().integrated()`, `removeIntegrated(…)`: `{folder, server, llamaCpp, llamaCppArchive, llamaCppPage, llamaCppToDownload, downloadable: [{name, file, size, licence, source, needs}], runnable, chosen, models: [{name, size, licence, carried}], importing}` |
| `POST /api/model/integrated/import`, `/import/cancel` | `{path}` (a file of this computer: llama.cpp's release archive, a `.gguf`, or a model pack) | `integrated().startImport(…)` (refused at once when it cannot be imported), `cancelImport()`: the import's state, as `importing` gives it, `{status: idle\|running\|done\|failed\|cancelled, file, kind: pack\|gguf, step, done, total, message, model}`, which the page polls while it runs |
| `POST /api/model/integrated/download` | `{file}` (a model JTests downloads: `downloadable`'s) | `integrated().startDownload(…)`: the import's state, followed and cancelled as an import's |
| `GET /api/model/integrated/files?folder=` | | `integrated().browse(…)`, the import's chooser: `{folder, parent, roots, folders: [{name, path}], files: [{name, path, size, kind}]}` (empty `folder`: the user's downloads) |
| `POST /api/model/available` | `{provider, url, apiKey, unasked}` | `ModelChoice.availableModels(…)`: `{models}`, the names the provider serves (the key typed, else the one kept); `{askFirst: true}` when the page asks on its own (`unasked`) and the key would leave this computer: only a click sends it there |
| `GET /api/chat` | | `JTests.state()`: `{site, connection, url, message, testName, request, open, login, steps, firstStepNumber, checks, testSource, ready, demo, windowShown, chat: [{kind, text}], working, showing}` (`windowShown`: the browser has a window; `showing`: the user shows what to do there, the page reading the state again meanwhile); `kind`: `user`, `queued`, `info`, `done`, `problem`, or `login-needed` (a problem the site's login settles: the page offers to give it on that line) |
| `POST /api/chat/test`, `/site` | `{site, name}`, `{site}` | `JTests.chooseTest(…)` (an empty name: none), `switchSite(…)`: the test worked on there this session |
| `POST /api/chat/create`, `GET /api/chat/name?site=&name=` | `{site, name}` | `createTest(…)`; `nameRefusal(…)`: `{refusal}`, null when the name can be used |
| `POST /api/chat/say`, `/stop` | `{message}` | `JTests.chat(…)`: a change of the steps done at once, else the builder set to work (`working`), a message sent meanwhile enqueued; `stopWork()`: at once |
| `POST /api/chat/steps/remove`, `/steps/move`, `/steps/rename`, `/steps/login-by-hand` | `{number}`, `{number, target, before}`, `{number, caption}`, `{}` | the step buttons: `JTests.chat(ChatCommand)` with the `ChatCommand` record itself, taken as the message it stands for (`ChatCommand.said()`, which the chat shows): the same checks and chat lines as typed, nothing read back from words |
| `POST /api/chat/show`, `/show/done` | `{}` | "Let me show you" and "done": `JTests.chat(new ChatCommand.ShowYou())`, `DoneShowing()`, taken as the words they stand for |
| `POST /api/chat/connect`, `/connect/confirm`, `/disconnect` | `{site}` | `connect(…)`, `confirmLoggedIn()` (a login by hand done), `disconnect()` |
| `GET /api/chat/run` | | the test's last run: `{run}` |
| `POST /api/chat/demo`, `/demo/next`, `/demo/play`, `/demo/pause`, `/demo/stop` | `/demo`: `{pauseMs, movie?: gif\|mp4\|webm}`, `/play`: `{pauseMs}` | `JTests.startDemo(…)` (opens the window and plays; with `movie`, filmed, its movie written into the exports folder once it ends: the state's `movie`), `demoNext()`, `playDemo(…)` (plays on from the step shown), `pauseDemo()`, `stopDemo()`: the state's `demo`, `playing` while it plays |
| `GET /api/chat/movie/formats`, `GET /api/chat/movie?name=`, `POST /api/chat/movie/forget` | | the formats a movie may be written as here (`["gif", …]`); a movie, by its file's name only, streamed; the movie's line put away (its file stays) |
| `GET /api/chat/page/dom` | | `readDom()`: `{url, frames: [{url, html}], text}` |
| `POST /api/chat/page/analyse` | `{question, view: screenshot\|dom}` | `analysePage(…)`: `{question, answer}` (the question asked) |
| `GET /api/workspace` | | `{folder}` |
| `GET /api/sites`, `POST /api/sites/save`, `/delete` | `{id, name, url}`, `{site}` | `Workbench.sites()`: `all()`, `save(…)` (JTests itself refused), `delete(…)`: `{id, name, url, loginSet}` |
| `POST /api/sites/login`, `/logout` | `{site, username, password}`, `{site}` | `JTests.giveLogin(…)` (a message that waited for it said again), `sites().forgetLogin(…)` |
| `GET /api/sites/map?site=`, `POST /api/sites/map/analyse`, `/stop`, `/notes` | `{site}`, `{site, notes}` | `JTests.siteMaps()`, `analyseSite(…)`: `{site, pages, complete, analysedAt, summary, describedBy, notes, markdown, file, running, found, at, naming, note, needsLogin}`; `needsLogin`: the last analysis stopped at the login page, not given or refused (`SiteMaps.analysis`: this session's, else as the map's file tells it) |
| `GET /api/tests?site=`, `POST /api/tests/delete` | `{site, name}` | `library().tests(…)`: `[{name, request, created, checks, writtenByHand, lastStatus, lastRunAt, hasPlan, editedByHand, demoable, suites}]` (`suites`: the suites that run it; `demoable`: `SavedTest.demoable()`, its plan kept and still its file's — Build works on it, Demo plays it), `JTests.deleteTest(…)` |
| `GET /api/tests/source?site=&name=` | | `library().source(…)`: `{name, source}`, a test's or a suite's Java |
| `GET`/`POST /api/tests/plan` | `{site, name, steps: [{from, caption, expected}]}` | `library().plan(…)`, `JTests.editTest(…)`: the plan's steps; edited, the test written again (and shown so by Build when it works on it) |
| `GET /api/tests/export?site=&tests=A,B&suites=S&format=jtests\|maven\|gradle\|playwright` | | `transfer().export(…)`: the file, `Content-Disposition: attachment; filename="<site>-tests.jtests.json"` (or `-maven.zip`, `-gradle.zip`, `-playwright.zip`); a suite's tests come with it |
| `POST /api/tests/export/runnable` | `{site, tests, suites}` | `transfer().exportRunnable(…)`, the format `runnable` of the page's Export: the ready-to-run suite written into the exports folder, a minute or so: `{file, fileName, size, platform}` (`linux`, `windows`); refused (409) with why when a part or its licence is missing |
| `GET /api/tests/export/file?name=` | | `transfer().exportedFile(…)`: that file, streamed from the disk (a handler of its own: hundreds of megabytes), as an attachment; 404 for a name that is not a ready-to-run suite's of the exports folder |
| `POST /api/tests/import/preview`, `/import` | `{site, file, replace, trustHandWritten}` (`file`: the JTests file's text) | `transfer().preview(…)`, `JTests.importTests(…)` (Build, on a test replaced, works on none): `{fromSite, fromUrl, jtests, exportedAt, handWritten, tests: [{name, request, handWritten, note, exists, action, reason}], suites: [{name, title, tests, exists, action, reason}]}`; `action`: `add`, `replace`, `skip` (with its `reason`) |
| `GET /api/suites?site=`, `POST /api/suites/save`, `/delete` | `{site, name, title, tests, create}` | `library().suites(…)`, `saveSuite(…)` (the suite of that name replaced), or with `create`, `createSuite(…)` (refused under a name the site has), `deleteSuite(…)` |
| `GET /api/runs?site=`, `GET /api/runs/one?site=&id=` | | `runs().list(…)`, `find(…)`: `{id, title, status, passed, failed…}`, with `results` (each with its `summary` and `waitingFor`: why it failed, in brief, as `FailureSummary` reads it) and `output` for one run |
| `POST /api/runs/start`, `/cancel` | `{site, tests, suite, watch}`, `{id}` | `runs().start(…)` (a site that is JTests itself refused), `cancel(…)` |
| `GET /api/runs/report?site=&id=`, `/screenshot?site=&id=&name=` | | `runs().report(…)`: Markdown; `screenshot(…)`: PNG |

Its TypeScript mirror is `frontend/src/app/api.service.ts`.

## Where a new feature goes

1. **core**: the business — the model, the rules, the state — with its tests (`core/src/test`), no HTTP.
2. **api**: an endpoint in `BuildApi` (Build), `WorkbenchApi` (sites, tests, suites, runs) or `JTestsApi` (the model) reading the request, calling core, returning a Map/List tree (a refusal is a
   `WebServer.Refusal`, which the page reads with `apiErrorMessage`); tested against a `WebServer` on port 0.
3. **frontend**: a method in `ApiService`, a component showing its answer, a route in `app.routes.ts`; tested with
   vitest (`*.spec.ts`), the HTTP calls faked by `HttpTestingController`. Its words are keys of the api module's
   `texts.properties` and `texts_fr.properties` (`{{ 'key' | t }}`, written whole, one per sentence): the specs read
   the English ones (`testing-texts.ts`), and `PageTextsTest` checks that both languages have every key the page asks
   for and that the page shows no English of its own.
4. **What the chat says** is a `Said` (core): a key of core's `said.properties` and `said_fr.properties`, and its
   values — numbers, a user's or a model's words as they came (`Said.asIs`), other sentences. A chat line, a
   `JTestsException`, the state's message keep it as it is, and the API writes it in the page's language at each
   request (`said.in(exchange.language())`), so the chat's lines change language with the page. Keys are written whole,
   a count's as `.one` and `.other` (`Said.count`); `SaidTextsTest` checks that both languages have the same keys and
   values, and that every module asks only for keys there and for each of them. The log, a model's prompt and what it
   is told of its refused answers stay English (`said.english()`).
5. **What users say to the chat** is a corpus, `core/src/test/resources/…/build/chat-corpus*.tsv` (a shop's test, a
   library's): each sentence, in
   English or French, with where it should go — steps to add, the chat asking, a change the model reads, or the command
   the chat reads itself — and whether it does (`ok`, `gap`, `decide`). `ChatCorpusTest` reads each with no model, as
   the conversation does, writes every outcome to `core/target/chat-corpus/report.tsv`, and fails when an `ok` case
   breaks or a `gap` case passes. Half of it is held out: written apart from the code, its failures read only once a
   round of fixes is done. A change to how the chat reads (`ChatReader`, `StepNumbering`, `EditKind`) is measured there
   first, its sentences added.

**What goes through `JTests`, and what does not.** Anything about Build goes through `JTests`: the chat, the test it
works on, its browser, its demo, the page it reads — `BuildApi` calls `JTests` only, its state included
(`JTests.state()`), and reads core's types only to translate them (a step's number, a view's JSON name). So does an operation that joins parts, or that Build must hear of: a login given (a message
waiting for it is said again), a test edited or deleted from its page, or replaced by an import (Build may be working on it), a site's
analysis (given the site's login). A plain read or write of one part is called on that part directly:
`workbench().sites()`, `library()`, `runs()`, `transfer()` (an export, an import's preview), `siteMaps()`, and `modelChoice()` for the model. Such a part keeps its
own rules — `Sites.save` and `RunScheduler.start` refuse JTests' own page (`OwnAddress`), `TestLibrary` a name taken —
so the API decides nothing either way. The one other call is wiring: `JTestsApi.endpoints` gives `OwnAddress` the
port of the server it is mounted on, once, which the server knows from its start, before any request.

## How the program finds what it runs on

- **Playwright's Node.js and browsers** (`PlaywrightInstallation.find()`): the system properties `jtests.node` and
  `jtests.browsers`; else a project's `external/` up to four folders above the working folder or the jar
  (`external/node`, `external/playwright/browsers`); else a distribution's `node/` beside the jar, and no browser.
- **The browser to drive** (`PlaywrightInstallation.channel`): the one `--browser` names; else Playwright's Chromium
  in a project; else the installed Chrome, then Edge (`InstalledBrowsers`) — refused, with what to do, if neither.
- **The integrated models** (`IntegratedModels`): llama.cpp's server in JTests' data folder (`~/.jtests/llm`, beside the
  workspace: its release archive or a pack imported), else in `llm/` beside the jar (or the `jtests.llm` property: a 1.2.0 with-model
  distribution); the models in the data folder's `models/`, and that `llm/`'s `model.gguf` (and `models/`), listed
  first — the one an empty choice runs.
- **What a ready-to-run suite carries** (`ProgramFiles.find()`): the program's jar, from `Launcher`'s code source (a
  folder of classes is refused); the runtime, `java.home`; Node.js, `PlaywrightInstallation.find()`'s, its `LICENSE`
  beside it or above its `bin/`; the licences beside the jar (`licences/`, `LICENSE`, `NOTICE`: a distribution), else
  a source build's (`app/target/dist/licences`, which every build collects, `app/src/licences`, and the project's
  `LICENSE` and `NOTICE`). The platform is this JVM's, Linux or Windows on x64 (`core.Platform`, which an integrated model's llama.cpp and a model pack name too).
- **What each distribution holds**: `app/src/assembly/` — `base-*` the program, its runtime, Node.js and the licences;
  `model-pack-*` a model pack, `llm/` alone, its manifest written by `ModelPackBuild` (profile `dist-model`)
  ([COMPONENTS.md](COMPONENTS.md)).

## What is left for later

The reviews before and after 1.0.0 fixed the bugs they found and gave the business its structure: Build's session split
into its connection and its draft, the workbench into the sites, the test library and the runs, the workspace's records
typed, one address rule, one home for the tests' environment. What remains:

- **`BuildSession`** is still past its threshold (755 lines), once the conversation (`Conversation`) and the demo
  (`DemoControl`) have left it. It keeps the test's lifecycle (new, created, loaded, cleared, edited), the connection
  and the login, the moves the builder asks for (`proposeNext`, `performAction`, `performCheck`: about 125 lines, which
  could go to the builder's side), the replay to the test's last step (`cutForChange`, `putBack`, `playToTheEnd`,
  `goToTheLastStep`: about 80 lines), and publishing the state. The replay stays: it reads and writes the session's
  `ready`, `afterLogin` and `message` and opens the site through it, so a class of its own would need all of them
  back. One read of the page's state is left in the builder: `TestBuilder.build` checks `ready` once the site is
  opened or the steps played again, and says the state's `message` when it is not.
- **One name per concept** across Java, JSON and TypeScript: Build is named so everywhere (`core.build`, `BuildApi`,
  the page's `build/`) but in the API's routes, still `/api/chat/*`; `siteId` / `site`, "embedded" / "integrated" (the
  page says "integrated").
- Smaller: `PlaywrightBrowser.Channel` as a top-level type, the OS checks in one place (`Platform` holds the platforms; `os.name` is still read in `browser` and `model`), `SuiteWriter`'s literals in a
  `JavaLiterals` class, a parity test between `JUnitTestWriter.statement`/`locator` and
  `PlaywrightBrowser.perform`/`locator`.
