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
| | `….core.guide` | `GuideSession` — the page's chat: its **Build** mode is the guide, its **Demo** mode the `Demo` (the API's routes are `/api/chat/*`): the chat that writes a test — connect, guide step by step, replay, the page's DOM and analysis — under one lock; its `SiteConnection` (the browser, the login, the origin), `Guide` (the request, the plan's steps, the step on offer, the expected result awaited) and `Demo` (a saved plan shown one step per Next) |
| | `….core.workbench` | `Workbench`, which holds `Sites` (the sites, their logins in memory), `TestLibrary` (tests and suites) and `RunScheduler` (runs, one at a time); `Workspace` (the files, and the records it keeps: `TestRecord` with its plan in `PlanJson`, `TestSuite`, `RunRecord` in `RunJson`, a run's screenshots); `TestRun` (a run as it goes), `RunStatus`, `RunReport` (a run's Markdown bug report), `PlanEdit`, `Site`, `SavedTest` |
| | `….core.step` | a step: `GuideStep`, `StepAction` (the closed set, its checks), `Target` (how an element is found), `StepParser` (a model's answer, or a stored step, read and checked), `StepJson` (a step in that very shape) |
| | `….core.prompt` | what a model is asked: `StepPrompt` (the next step), `PagePrompt` (a screenshot or the DOM analysed) |
| | `….core.plan` | `TestPlan` (a test the chat made: its steps from the login, step 1, on, and the rule that numbers them), `PlanStep` (a plan's step: an action and its expected result) |
| | `….core.script` | `PlaywrightTestWriter` (a plan as a JUnit 5 class of one ordered test per step), `TestEnvironment` (the variables a saved test reads, and a run's environment), `SuiteWriter` (a JUnit Platform suite), `JavaNames` (the names allowed) |
| | `….core.port` | `GuidedBrowser`, `LanguageModel`, `LanguageModels`, `ModelRequest`, `ModelSettings`, `ModelSettingsStore`, `TestExecutor` |
| `browser` | `org.jtools.jtests.browser` | `PlaywrightBrowser` (every call on the one thread that owns Playwright), `LoginFormFiller`, `StepHighlighter`, `DomReader`, `PlaywrightInstallation` (Node.js, browsers, and which browser to drive), `InstalledBrowsers` (where Chrome and Edge are looked for); its test-jar: `FixtureApplication`, the runner's tests' too |
| `model` | `org.jtools.jtests.model` | `EmbeddedModel` (llama.cpp's llama-server, started from `llm/` beside the jar — or the `jtests.llm` property — on 127.0.0.1), `OpenAiCompatibleModel` (Ollama, vLLM… — the JDK's HttpClient), `ClaudeModel` (Anthropic's Java SDK), `ModelCatalogue` |
| `runner` | `org.jtools.jtests.runner` | `JUnitTestExecutor` (javac, then a JVM of its own, killed with what it started), `JUnitChildRunner` (that JVM's main: the JUnit Platform, each result told as a line) |
| `api` | `org.jtools.jtests.api` | `JTestsApi` (the model, and the others registered), `GuideApi` (the chat), `WorkbenchApi` (sites, tests, suites, runs), `ApiSteps` (a step as both answer it) |
| `frontend` | — (Angular) | the page: `chat/`, `tests/`, `suites/`, `runs/`, `sites/`, `model/`, `shared/` (the work bar, the code view); `SiteSelectionService` (the sites, the one worked on), `ModelStateService` (the model chosen) |
| `app` | `org.jtools.jtests.app` | the program: `Launcher`, a `WebApp` serving the API; `PreferencesModelSettingsStore` |

**The model's words are data, never code.** A model answers one step as JSON; `StepParser` accepts only the closed
set, `GuideSession` only an element the page has once and a URL of the site's origin; the test is written by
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
| `GET /api/chat` | | `GuideSession.state()`: `{site, connection, url, message, request, steps, proposal, finished, testName, checks, testSource}` |
| `POST /api/chat/connect` | `{site}` | `JTests.connect(…)` |
| `POST /api/chat/connect/confirm`, `/disconnect` | | `confirmLoggedIn()`, `disconnect()` |
| `POST /api/chat/guide` | `{request}` | `startGuide(…)` |
| `POST /api/chat/next`, `/perform` | | `proposeNext()`, `performProposal()` |
| `POST /api/chat/reject` | `{reason}` | `rejectProposal(…)` |
| `POST /api/chat/replay` | `{pauseMs}` | `replay(…)` |
| `POST /api/chat/reset` | | `resetGuide()`: the chat cleared for a new test, the browser kept |
| `POST /api/chat/expected/skip` | | `skipExpected()`: the last step kept without an expected result |
| `POST /api/chat/demo`, `/demo/next`, `/demo/stop` | `{site, test}` | `JTests.startDemo(…)`, `demoNext()`, `stopDemo()`: the state's `demo` |
| `POST /api/chat/save` | `{name}` | `JTests.saveGuide(…)`: the test saved, `{name, request, created, checks, byHand, lastStatus, lastRunAt}` |
| `GET /api/chat/page/dom` | | `readDom()`: `{url, frames: [{url, html}], text}` |
| `POST /api/chat/page/analyse` | `{question, view: screenshot\|dom}` | `analysePage(…)`: `{question, answer}` (the question asked) |
| `GET /api/workspace` | | `{folder}` |
| `GET /api/sites`, `POST /api/sites/save`, `/delete` | `{id, name, url}`, `{site}` | `Workbench.sites()`: `all()`, `save(…)`, `delete(…)`: `{id, name, url, loginSet}` |
| `POST /api/sites/login`, `/logout` | `{site, username, password}`, `{site}` | `sites().setLogin(…)`, `forgetLogin(…)` |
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

- **`GuideSession`** is at its threshold (about 500 lines): its public records (`State`, `TestLogin`, `DemoState`) could
  go to a file of their own when the next feature lands there.
- **One name per concept** across Java, JSON and TypeScript: the API's routes are `/api/chat/*` for the guide's
  operations, `siteId` / `site`, "embedded" / "integrated" (the page says "integrated").
- Smaller: `PlaywrightBrowser.Channel` as a top-level type, the OS checks in one place, `SuiteWriter`'s literals in a
  `JavaLiterals` class, a parity test between `PlaywrightTestWriter.statement`/`locator` and
  `PlaywrightBrowser.perform`/`locator`.
