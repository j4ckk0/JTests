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
| `core` | `org.jtools.jtests.core` | `JTests`, the one entry point: the model chosen, the chat, the workbench, and what joins them (the chat opened on a site with its login, its guide saved as a test); `Credentials`, in memory, scrubbed from every text |
| | `….core.guide` | `GuideSession`: the chat that writes a test — connect, guide step by step, replay, the page's DOM and analysis |
| | `….core.workbench` | `Workbench` (sites, their logins in memory, tests, suites, runs one at a time), `Workspace` (the files), `TestRun` (a run as it goes), `Site`, `SavedTest`, `TestSuite` |
| | `….core.step` | a step: `GuideStep`, `StepAction` (the closed set, its checks), `Target` (how an element is found), `StepParser` (a model's answer read and checked) |
| | `….core.prompt` | what a model is asked: `StepPrompt` (the next step), `PagePrompt` (a screenshot or the DOM analysed) |
| | `….core.script` | `PlaywrightTestWriter` (a guide as a JUnit 5 test), `SuiteWriter` (a JUnit Platform suite), `JavaNames` (the names allowed) |
| | `….core.port` | `GuidedBrowser`, `LanguageModel`, `LanguageModels`, `ModelSettings`, `ModelSettingsStore`, `TestExecutor` |
| `browser` | `org.jtools.jtests.browser` | `PlaywrightBrowser` (every call on the one thread that owns Playwright), `LoginFormFiller`, `StepHighlighter`, `DomReader`, `PlaywrightInstallation`; its test-jar: `FixtureApplication`, the runner's tests' too |
| `model` | `org.jtools.jtests.model` | `OpenAiCompatibleModel` (Ollama, vLLM… — the JDK's HttpClient), `ClaudeModel` (Anthropic's Java SDK), `ModelCatalogue` |
| `runner` | `org.jtools.jtests.runner` | `JUnitTestExecutor` (javac, then a JVM of its own, killed with what it started), `JUnitChildRunner` (that JVM's main: the JUnit Platform, each result told as a line) |
| `api` | `org.jtools.jtests.api` | `JTestsApi` (the model, and the others registered), `GuideApi` (the chat), `WorkbenchApi` (sites, tests, suites, runs) |
| `frontend` | — (Angular) | the page: `chat/`, `tests/`, `suites/`, `runs/`, `sites/`, `model/`, `shared/` (the work bar, the code view); `WorkspaceService` (the sites, the one worked on, the model) |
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

A refusal is `{"error"}` with 409 (not now: not connected, no model, a name taken, a run under way…) or 400
(malformed). A site is named by `?site=` or the body's `site`.

| Endpoint | Body | core |
|---|---|---|
| `GET`/`POST /api/model` | `{provider, url, model, apiKey}` | `JTests.modelSettings()`, `useModel(…)` |
| `GET /api/chat` | | `GuideSession.state()`: `{site, connection, url, message, request, steps, proposal, finished, testName, checks, testSource}` |
| `POST /api/chat/connect` | `{site}` | `JTests.connect(…)` |
| `POST /api/chat/connect/confirm`, `/disconnect` | | `confirmLoggedIn()`, `disconnect()` |
| `POST /api/chat/guide` | `{request}` | `startGuide(…)` |
| `POST /api/chat/next`, `/perform` | | `proposeNext()`, `performProposal()` |
| `POST /api/chat/reject` | `{reason}` | `rejectProposal(…)` |
| `POST /api/chat/replay` | `{pauseMs}` | `replay(…)` |
| `POST /api/chat/save` | `{name}` | `JTests.saveGuide(…)`: the test saved |
| `GET /api/chat/page/dom` | | `readDom()`: `{url, frames: [{url, html}]}` |
| `POST /api/chat/page/analyse` | `{question, view: screenshot\|dom}` | `analysePage(…)`: `{answer}` |
| `GET /api/workspace` | | `{folder}` |
| `GET /api/sites`, `POST /api/sites/save`, `/delete` | `{id, name, url}`, `{site}` | `Workbench.sites()`, `saveSite(…)`, `deleteSite(…)`: `{id, name, url, loginSet}` |
| `POST /api/sites/login`, `/logout` | `{site, username, password}`, `{site}` | `setLogin(…)`, `forgetLogin(…)` |
| `GET /api/tests?site=`, `POST /api/tests/delete` | `{site, name}` | `tests(…)`: `[{name, request, created, checks, byHand, lastStatus, lastRunAt}]`, `deleteTest(…)` |
| `GET /api/tests/source?site=&name=` | | `source(…)`: a test's or a suite's Java |
| `GET /api/suites?site=`, `POST /api/suites/save`, `/delete` | `{site, name, title, tests}` | `suites(…)`, `saveSuite(…)`, `deleteSuite(…)` |
| `GET /api/runs?site=`, `GET /api/runs/one?site=&id=` | | `runs(…)`, `run(…)`: `{id, title, status, passed, failed, results, output…}` |
| `POST /api/runs/start`, `/cancel` | `{site, tests, suite, watch}`, `{id}` | `startRun(…)`, `cancelRun(…)` |

Its TypeScript mirror is `frontend/src/app/api.service.ts`.

## Where a new feature goes

1. **core**: the business — the model, the rules, the state — with its tests (`core/src/test`), no HTTP.
2. **api**: an endpoint in `JTestsApi` reading the request, calling core, returning a Map/List tree (a refusal is a
   `WebServer.Refusal`, which the page reads with `apiErrorMessage`); tested against a `WebServer` on port 0.
3. **frontend**: a method in `ApiService`, a component showing its answer, a route in `app.routes.ts`; tested with
   vitest (`*.spec.ts`), the HTTP calls faked by `HttpTestingController`.
