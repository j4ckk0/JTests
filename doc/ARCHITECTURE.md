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
| `core` | `org.jtools.jtests.core` | `JTests`, the one entry point: the model chosen, the chat, the workbench, and what joins them (the chat opened on a site with its login, its guide saved as a test); `Credentials`, in memory, scrubbed from every text; `WebAddress` (a site's address, and the origin a guide stays on) |
| | `….core.guide` | `GuideSession` — the page's **Build** (the API's routes are `/api/chat/*`), under one lock: the test worked on, its state for the page (`GuideState`) and conversation (`ChatLog`); `ChatCommand` (what a message asks: a change of the steps, or steps to add, one per line); `TestBuilder` (the steps a message asks for found by the model and added on a thread of its own, the test's steps played again first, said in the chat as it goes; `Stop` interrupts its wait); `StepAsker` (the model's answer for one step, checked); `SiteConnection` (the browser, out of sight or in a window, the login, the origin), `Guide` (the plan's steps, the step on offer, the expected result awaited), `Demo` (the test shown in a window from its start) and `DemoPlayer` (the demo played to its end, a pause before each step, on a thread of its own) |
| | `….core.workbench` | `Workbench`, which holds `Sites` (the sites, their logins in memory), `TestLibrary` (tests and suites) and `RunScheduler` (runs, one at a time); `Workspace` (the files, and the records it keeps: `TestRecord` with its plan in `PlanJson`, `TestSuite`, `RunRecord` in `RunJson`, a run's screenshots); `TestRun` (a run as it goes), `RunStatus`, `RunReport` (a run's Markdown bug report), `PlanEdit`, `Site`, `SavedTest` |
| | `….core.step` | a step: `GuideStep`, `StepAction` (the closed set, its checks), `Target` (how an element is found), `StepParser` (a model's answer, or a stored step, read and checked), `StepJson` (a step in that very shape) |
| | `….core.prompt` | what a model is asked: `StepPrompt` (the next step), `ElementMatches` (the page's elements that match the request, put first), `PageChanges` (what the last step changed), `SiteMapPrompt` (the site map's part for a step), `PageNamesPrompt` (what a site's pages are for and are called), `PagePrompt` (a screenshot or the DOM analysed) |
| | `….core.sitemap` | a site's map: `SiteMapper` (its pages found by their links, out of sight — never a button, a form, nor a way out), `SiteMaps` (an analysis per site on a thread of its own, then the pages named by the model), `SiteMap`, `PageKey` (a page's key: its path, "?…" for any query), `SiteMapMarkdown` (`site.md`, the user's notes kept) |
| | `….core.plan` | `TestPlan` (a test the chat made: its steps from the login, step 1, on, and the rule that numbers them), `PlanStep` (a plan's step: an action and its expected result) |
| | `….core.script` | `PlaywrightTestWriter` (a plan as a JUnit 5 class of one ordered test per step), `TestEnvironment` (the variables a saved test reads, and a run's environment), `SuiteWriter` (a JUnit Platform suite), `JavaNames` (the names allowed) |
| | `….core.port` | `GuidedBrowser`, `LanguageModel`, `LanguageModels`, `ModelRequest`, `ModelSettings`, `ModelSettingsStore`, `TestExecutor` |
| `browser` | `org.jtools.jtests.browser` | `PlaywrightBrowser` (every call on the one thread that owns Playwright), `LoginFormFiller`, `StepHighlighter`, `DemoPointer` (the demo's drawn pointer), `ElementLister` (the elements a step can act on), `PageOutliner` (what a site map keeps of a page), `DomReader`, `PlaywrightInstallation` (Node.js, browsers, and which browser to drive), `InstalledBrowsers` (where Chrome and Edge are looked for); its test-jar: `FixtureApplication`, the runner's tests' too |
| `model` | `org.jtools.jtests.model` | `EmbeddedModel` (llama.cpp's llama-server, started from `llm/` beside the jar — or the `jtests.llm` property — on 127.0.0.1), `OpenAiCompatibleModel` (Ollama, vLLM… — the JDK's HttpClient), `ClaudeModel` (Anthropic's Java SDK), `ModelCatalogue` |
| `runner` | `org.jtools.jtests.runner` | `JUnitTestExecutor` (javac, then a JVM of its own, killed with what it started), `JUnitChildRunner` (that JVM's main: the JUnit Platform, each result told as a line) |
| `api` | `org.jtools.jtests.api` | `JTestsApi` (the model, and the others registered), `GuideApi` (the chat), `WorkbenchApi` (sites, tests, suites, runs), `ApiSteps` (a step as both answer it) |
| `frontend` | — (Angular) | the page: `chat/`, `tests/`, `suites/`, `runs/`, `sites/`, `model/`, `shared/` (the work bar, the code view); `SiteSelectionService` (the sites, the one worked on), `ModelStateService` (the model chosen) |
| `app` | `org.jtools.jtests.app` | the program: `Launcher`, a `WebApp` serving the API; `PreferencesModelSettingsStore` |

**The model's words are data, never code.** A model answers one step as JSON; `StepParser` accepts only the closed
set, `StepAsker` only an element the page has once and a URL of the site's origin (and, against a complete site map,
a page it knows); the test is written by
`PlaywrightTestWriter`, every text quoted as a Java literal. The page under guide is untrusted too: its text may hold
words meant to steer the model, which the prompts mark as data. **A saved test's `.java` is the test**: what is shown,
what runs; a suite's is written from its list.

What is not here is JToolsFramework's: `WebServer` (the endpoints, the page, the presence, the Host and Origin checks),
`Exchange` (what an endpoint reads of a request), `PageWatch` (the stop once the last page has gone), `WebApp` (the command
line, the Settings menu's port, the `.ini`, the log, the browser, and the endpoints `/api/settings`, `/api/about`,
`/api/quit`, `/api/log/open`), `@jtools/web` (the page's presence, the server's errors, the menu bar and its endpoints), the build (`jtools-parent`:
the page, the program's jar, the jlink distributions) and the scripts. Its `doc/CONCEPTS.md` says the conventions.

## The API

Each step of the chat's state carries `shown`, the step as a person reads it. The `/delete`, `/cancel` and
`/sites/delete` endpoints answer `{ok: true}`. A refusal is `{"error"}` with 409 (not now: not connected, no model, a name taken, a run under way…) or 400
(malformed). A site is named by `?site=` or the body's `site`.

| Endpoint | Body | core |
|---|---|---|
| `GET`/`POST /api/model` | `{provider: none\|embedded\|ollama\|openai-compatible\|claude, url, model, apiKey}` | `JTests.modelSettings()`, `useModel(…)`: `{provider, url, model, remote, apiKeySet, ready, embedded, ollamaUrl, claudeModel}` |
| `POST /api/model/available` | `{provider, url, apiKey}` | `JTests.availableModels(…)`: `{models}`, the names the provider serves (the key typed, else the one kept) |
| `GET /api/chat` | | `GuideSession.state()`: `{site, connection, url, message, testName, request, open, login, steps, firstStepNumber, checks, testSource, ready, demo, chat: [{kind, text}], working}` |
| `POST /api/chat/test`, `/site` | `{site, name}`, `{site}` | `JTests.chooseTest(…)` (an empty name: none), `switchSite(…)`: the test worked on there this session |
| `POST /api/chat/create`, `GET /api/chat/name?site=&name=` | `{site, name}` | `createTest(…)`; `nameRefusal(…)`: `{refusal}`, null when the name can be used |
| `POST /api/chat/say`, `/stop` | `{message}` | `JTests.chat(…)`: a change of the steps done at once, else the builder set to work (`working`), a message sent meanwhile enqueued; `stopWork()`: at once |
| `POST /api/chat/steps` | `{steps: [{from, caption, expected}]}` | `editSteps(…)` |
| `POST /api/chat/connect`, `/connect/confirm`, `/disconnect` | `{site}` | `connect(…)`, `confirmLoggedIn()` (a login by hand done), `disconnect()` |
| `GET /api/chat/run` | | the test's last run: `{run}` |
| `POST /api/chat/demo`, `/demo/next`, `/demo/play`, `/demo/pause`, `/demo/stop` | `/demo`, `/play`: `{pauseMs}` | `JTests.playDemo(…)` (opens the window and plays), `demoNext()`, `playDemo(…)`, `pauseDemo()`, `stopDemo()`: the state's `demo`, `playing` while it plays |
| `GET /api/chat/page/dom` | | `readDom()`: `{url, frames: [{url, html}], text}` |
| `POST /api/chat/page/analyse` | `{question, view: screenshot\|dom}` | `analysePage(…)`: `{question, answer}` (the question asked) |
| `GET /api/workspace` | | `{folder}` |
| `GET /api/sites`, `POST /api/sites/save`, `/delete` | `{id, name, url}`, `{site}` | `Workbench.sites()`: `all()`, `save(…)`, `delete(…)`: `{id, name, url, loginSet}` |
| `POST /api/sites/login`, `/logout` | `{site, username, password}`, `{site}` | `JTests.giveLogin(…)` (a message that waited for it said again), `sites().forgetLogin(…)` |
| `GET /api/sites/map?site=`, `POST /api/sites/map/analyse`, `/stop`, `/notes` | `{site}`, `{site, notes}` | `JTests.siteMaps()`, `analyseSite(…)`: `{site, pages, complete, analysedAt, summary, describedBy, notes, markdown, file, running, found, at, naming, note}` |
| `GET /api/tests?site=`, `POST /api/tests/delete` | `{site, name}` | `library().tests(…)`: `[{name, request, created, checks, byHand, lastStatus, lastRunAt}]`, `deleteTest(…)` |
| `GET /api/tests/source?site=&name=` | | `library().source(…)`: `{name, source}`, a test's or a suite's Java |
| `GET`/`POST /api/tests/plan` | `{site, name, steps: [{from, caption, expected}]}` | `library().plan(…)`, `editPlan(…)`: the plan's steps; edited, the test written again |
| `GET /api/suites?site=`, `POST /api/suites/save`, `/delete` | `{site, name, title, tests}` | `library().suites(…)`, `saveSuite(…)`, `deleteSuite(…)` |
| `GET /api/runs?site=`, `GET /api/runs/one?site=&id=` | | `runs().list(…)`, `find(…)`: `{id, title, status, passed, failed…}`, with `results` and `output` for one run |
| `POST /api/runs/start`, `/cancel` | `{site, tests, suite, watch}`, `{id}` | `runs().start(…)`, `cancel(…)` |
| `GET /api/runs/report?site=&id=`, `/screenshot?site=&id=&name=` | | `runs().report(…)`: Markdown; `screenshot(…)`: PNG |

Its TypeScript mirror is `frontend/src/app/api.service.ts`.

## Where a new feature goes

1. **core**: the business — the model, the rules, the state — with its tests (`core/src/test`), no HTTP.
2. **api**: an endpoint in `GuideApi` (the chat), `WorkbenchApi` (sites, tests, suites, runs) or `JTestsApi` (the model) reading the request, calling core, returning a Map/List tree (a refusal is a
   `WebServer.Refusal`, which the page reads with `apiErrorMessage`); tested against a `WebServer` on port 0.
3. **frontend**: a method in `ApiService`, a component showing its answer, a route in `app.routes.ts`; tested with
   vitest (`*.spec.ts`), the HTTP calls faked by `HttpTestingController`.

## How the program finds what it runs on

- **Playwright's Node.js and browsers** (`PlaywrightInstallation.find()`): the system properties `jtests.node` and
  `jtests.browsers`; else a project's `external/` up to four folders above the working folder or the jar
  (`external/node`, `external/playwright/browsers`); else a distribution's `node/` beside the jar, and no browser.
- **The browser to drive** (`PlaywrightInstallation.channel`): the one `--browser` names; else Playwright's Chromium
  in a project; else the installed Chrome, then Edge (`InstalledBrowsers`) — refused, with what to do, if neither.
- **The integrated model** (`EmbeddedModel`): `llm/` beside the jar, holding `llama-server` and `model.gguf`.
- **What each distribution holds**: `app/src/assembly/` — `base-*` the program, its runtime, Node.js and the licences;
  `llm-*` the integrated model ([COMPONENTS.md](COMPONENTS.md)).

## What is left for later

The reviews before and after 1.0.0 fixed the bugs they found and gave the business its structure: the chat split into
its connection and its guide, the workbench into the sites, the test library and the runs, the workspace's records
typed, one address rule, one home for the tests' environment. What remains:

- **`GuideSession`** is past its threshold (about 900 lines): the test's creation and loading, the demo's operations
  and the builder's waits are three parts that could go to classes of their own.
- **One name per concept** across Java, JSON and TypeScript: the API's routes are `/api/chat/*` for the guide's
  operations, `siteId` / `site`, "embedded" / "integrated" (the page says "integrated").
- Smaller: `PlaywrightBrowser.Channel` as a top-level type, the OS checks in one place, `SuiteWriter`'s literals in a
  `JavaLiterals` class, a parity test between `PlaywrightTestWriter.statement`/`locator` and
  `PlaywrightBrowser.perform`/`locator`.
