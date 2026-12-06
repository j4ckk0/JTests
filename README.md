# JTests

**A test workbench that writes Playwright tests by chatting.** Add the web site to test and give its login for the
session; in the **Chat**, say what a test should do — *“create an order for three boxes of tea and check it is
saved”*. JTests opens the site in a browser it drives, logs in, and a language model proposes the steps one at a time,
each highlighted in the window: you say **Do it** (or **Not this one**). It ends with checks, and you **save it as a
JUnit 5 test** for Playwright for Java. Then the **Tests** view lists them with their last result, runs them — the
browser hidden, or shown to watch —, shows their Java source; **Suites** puts them together; **Runs** follows each
run live, its failures with their messages and traces.

The chat also **reads the page's DOM** and has the model **analyse the page** — from a screenshot, or from that DOM:
*“is anything wrong on this form?”*

Playwright is a trademark of Microsoft Corporation, Claude a trademark of Anthropic, PBC; JTests is not affiliated
with either (NOTICE lists every third party).

## How it works

```
 JTests' page               the program (Java)                              the browser it drives
 ┌──────────────────┐ HTTP ┌───────────────────────────────────────────┐ Playwright ┌─────────────────────┐
 │ site · login ·   │────▶ │ api ─▶ core: the chat (GuideSession)      │──────────▶ │ the site under test │
 │ chat · tests ·   │ JSON │              the workbench: sites, tests, │            └─────────────────────┘
 │ suites · runs ·  │      │              suites, runs (Workspace)     │
 │ model            │      │ model: Ollama · a server · Claude         │  a JVM of its own per run:
 └──────────────────┘      │ runner: javac, then JUnit ───────────────────▶ the tests, on the JUnit Platform
                           └───────────────────────────────────────────┘
```

1. **Log in**: JTests finds the login form (a password field, the login field of its form — on one page or two —,
   the button that sends them). Single sign-on, a second factor or a captcha it cannot pass: you log in by hand in
   the window, then press *I am logged in*.
2. **One step at a time**: the page is read as its accessibility tree (Playwright's ARIA snapshot); the model answers
   with one step as JSON, from a **closed set** — click, fill, select, tick, untick, press, hover, navigate, and the
   checks expect_visible and expect_text — or done. JTests checks it: an action of the set, an element the page has
   exactly once, a URL of the site's own origin. A refused answer is asked again with the reason (three tries). The
   step is highlighted; you agree; it is done — a check is verified there and then.
3. **The test** is written by JTests from the steps done — never by the model —: a JUnit 5 class, a fresh browser
   context for it, the login as the guide did it (then checked gone), the steps, the checks as Playwright assertions.
   It is compiled when saved, and refused if it does not.
4. **A run** compiles the tests (or the suite) with the program's own javac and runs them in a JVM of its own on the
   JUnit Platform, the site's login in its environment; each result comes back as it ends. One run at a time; a run
   stopped is killed with its browser.

## The workspace

The sites and their tests are kept in `~/.jtests/workspace` (`--workspace DIR` for another folder), shown in
*Sites*:

```
sites.json                     the sites: name, address — never a login
sites/<site>/java/<Name>.java  the tests and the suites: what is shown, and what runs (edit them by hand if you wish)
sites/<site>/tests/<Name>.json what JTests knows of a test: its request, when, its checks
sites/<site>/suites/<Name>.json  a suite: its title, its tests in order — its .java is written from it
sites/<site>/runs/<id>.json    each run: its results, the end of its output — scrubbed of the login
```

A test runs elsewhere too: JUnit 5 and Playwright for Java on the classpath, `JTESTS_USERNAME` and `JTESTS_PASSWORD`
in the environment (`JTESTS_HEADLESS=false` to watch it, `JTESTS_SLOW_MO=500` to watch it slowly,
`JTESTS_BROWSER_CHANNEL=chrome` for an installed Chrome).

## Your data

- **Each site's login** stays in the program's memory while it runs: never written to disk — the workspace holds
  none —, nor to the log, the model's prompt or a test (which reads it from its environment). It is given again at
  each start of JTests. Wherever they appear in a page, a DOM or an error, they are replaced by
  `{{username}}` and `{{password}}` before anything leaves the guided browser. A screenshot cannot be scrubbed: what
  the window shows is what the model sees.
- **The language model**: none until you choose one. **Ollama** (or any OpenAI-compatible server you run) keeps
  everything on your computer or network. **Claude** sends what JTests reads of the application — the pages'
  structure and DOM, the screenshots you analyse, your requests — to Anthropic; the page says so where you choose it.
  Its API key is kept in memory only (or read from `ANTHROPIC_API_KEY`).
- **Nothing is installed in the application under guide, nor in the browser**: the DOM is read and the steps are done
  through the browser's own debugging connection (Playwright). The only thing JTests adds to a page is the step's
  highlight, an overlay removed before the page is read or acted on.
- **Your right to automate**: guide only applications you are entitled to use this way — read their terms of use.
  Some forbid automated access.

## Using it

`scripts/linux/run.sh` opens JTests' page. Above every view, the **work bar**: the site worked on, its login for
this session (a click on it gives it), the language model. On the left, the views:

| View | What you do there |
|---|---|
| **Chat** | *Open the site*, then say what the test should do. Each step: *Do it*, or *Not this one* (with why — the model is told). *Do the steps without asking* runs them one after the other; *Replay* plays them again. Then name the test and *Save as test* — it tells you when it has no check yet. Switch the message to *ask about the page* (screenshot or DOM) to question the model about it; *Read it* shows the page's DOM. |
| **Tests** | The site's tests, their checks, their last result. Choose some: *Run* (*watch the browser* to see them), *Make a suite of them*, *Delete*. A test's page shows its Java source, with Copy and Download. |
| **Suites** | A suite: a name (a Java class), a title, tests picked and ordered. *Save*, *Run*, *Delete*; its JUnit class is shown. |
| **Runs** | Each run, live: its tests as they end, a failure's message and trace, the output; *Stop* while under way. |
| **Sites** | Add a site (a name, its address), change or remove it, give or forget its login for the session. |
| **Language model** | Ollama (its address, a model: `qwen2.5:7b` or larger guides better; a vision model such as `llama3.2-vision` or `qwen2.5vl` also reads screenshots), a server (its address, model, key), or Claude (`claude-opus-5-5`, your API key). |

`--browser chrome` or `--browser msedge` guides and runs the tests in the Chrome or Edge installed on your computer
instead of the project's Chromium (Playwright starts it with a profile of its own, without your extensions);
`--headless` guides without a window.

## Build and run

Everything the build needs comes from `external/` (see [Externals](#externals)): run `scripts/linux/setup.sh` once — the
other scripts offer to when it has not been run. JToolsFramework comes from Maven Central, or from the local Maven
repository where a clone of it puts it (its `scripts/install-locally.sh`).

```bash
scripts/linux/setup.sh                 # the externals: JDK 25, Maven, Node.js, each platform's jmods, Playwright's
                                       # driver and Chromium (once; scripts/linux/setup.local.sh does the last two)
scripts/linux/build.sh                 # mvn clean package: app/target/jtests.jar, every test (Java and the page's)
scripts/linux/build.sh -DskipTests     # extra arguments go to mvn
scripts/linux/ci.sh                    # quiet, the page's dependencies exactly as package-lock.json has them (npm ci)
scripts/linux/run.sh                   # build if needed, start, open the browser
scripts/linux/stop.sh                  # stop the servers still running (--keep-alive, --no-browser)
scripts/linux/package.sh               # the distributions, into releases/
```

On Windows, the same scripts end in `.bat`. The CI runs before every push once the hooks are enabled:
`git config core.hooksPath .githooks`.

### Running

```
scripts/linux/run.sh [--rebuild] [--port N] [--host H] [--no-browser] [--keep-alive] [--log-level LEVEL | --verbose]
               [--log-file FILE] [--lang LANG]
```

`scripts/linux/run.sh --help` says what each does. The port is the command line's, else the one chosen from the page's
Settings menu (`/api/settings`), else `jtests.ini`'s next to the jar (`port=8096`). The log goes to
`~/.jtests/logs/jtests.0.log` (`--log-file`, or `log.folder` in the `.ini`), its lines in English.

The framework answers four endpoints of its own beside the application's: `/api/settings` (the automatic stop, the
port), `/api/about` (name, version, log file), `/api/quit` and `/api/log/open`. The page's menu bar, `@jtools/web`'s
`<jtools-menu-bar>` in `frontend/src/app/app.html`, is their view: **File** ▸ Quit JTests; **Settings** ▸ Dark
theme (kept in the browser), Automatic stop (once the last page is closed), Server port…; **Logs** ▸ Open the log;
**Help** ▸ Embedded Java runtime…, About JTests…. The program's own menus go inside it, `<jtools-menu label="…">`.

**The page alone, live-reloaded**: start the server (`scripts/linux/run.sh --no-browser`), then `cd frontend && npm start`
serves the page on `http://localhost:4200/`, sending `/api` to the server (`frontend/proxy.conf.json`).

## Externals

Nothing the build needs is under source control nor taken from the machine: `scripts/linux/setup.sh` downloads it into
`external/` (ignored by git), as `externals.conf` names it — the versions live there and nowhere else.

| `external/` | What it is |
|---|---|
| `jdk/` | Temurin JDK 25 (every script's `JAVA_HOME`) |
| `maven/` | Maven, the build |
| `node/` | Node.js and npm, the page's build (run by Maven) |
| `jdk-linux.tar.gz` | the same JDK as its archive: the `jlink` that links the distributions' runtimes |
| `jmods-linux.tar.gz`, `jmods-windows.zip`, `jmods-macos.tar.gz` | each platform's jmods, which the runtimes are linked from |
| `playwright/package/` | Playwright's driver (playwright-core), unpacked from the `driver` jar `externals.conf` names (`PLAYWRIGHT_DRIVER`), of the pom's `playwright.version` |
| `playwright/browsers/` | the Chromium that driver drives, installed by it (`setup.local.sh`): about 700 MB |

The program runs Playwright's driver with `external/node` and the browsers of `external/playwright/browsers`
(`PlaywrightInstallation`, which looks for `external/` above the working folder and the jar; the system properties
`jtests.node` and `jtests.browsers` name others). Playwright's `driver-bundle` — a Node.js for every platform,
230 MB — is left out of the program.

## Packaging

`scripts/linux/package.sh` builds three self-contained distributions — nothing to install, a Java runtime inside, which
jlink trims to the modules the program needs: `releases/jtests-<version>-linux.tar.gz` and `-macos.tar.gz` (Apple
silicon; `jtests.sh`), and `releases/jtests-<version>-windows.zip` (`JTests.exe` without a console,
`jtests.bat` with one). A program formatting dates or numbers in French adds `jdk.localedata` to
`jtools.dist.modules.extra` in `pom.xml`: jdeps cannot see it, and without it the runtime formats them as in English. The version is said once, as `<revision>` in
`pom.xml`, with its four-part form `jtools.app.windowsVersion` for the `.exe`. Files the distributions carry besides
go in `app/src/dist/files/`.

**Not yet for JTests**: a distribution carries the program and a Java runtime — with the modules jdeps cannot see
and Playwright, the Claude SDK and the test runner need, `jdk.zipfs`, `jdk.unsupported` and `jdk.compiler`
(`jtools.dist.modules.extra` in `pom.xml`)
— but neither the Node.js that runs Playwright's driver nor Chromium; until it does (each platform's Node.js, and
Chromium installed at the first run), JTests runs from the project (`scripts/linux/run.sh`), or from a distribution
started in the project's folder, where it finds `external/`. Before a distribution is given to anyone, it must also carry
the third parties' licence texts and NOTICE files (NOTICE).

## Third-party resources

Every library the program carries, its source and its licence, is in NOTICE: Playwright for Java, Anthropic's Java
SDK and their dependencies — under the Apache License 2.0, except SLF4J API and Standard Webhooks (MIT) —, and
JUnit 5, to compile and run the saved tests, under the Eclipse Public License 2.0. All allow private and commercial
use and redistribution, with the licence texts and attributions kept; the EPL 2.0, a weak copyleft on JUnit's own
files (carried unmodified, so JTests' code is not bound by it), also asks a distribution to say where JUnit's
source is — NOTICE does. This is not legal advice: for a commercial distribution, have a lawyer read the terms. Chromium is downloaded on the developer's computer by Playwright's installer and not redistributed.
The program's jar does not yet merge the libraries' own NOTICE files: to do before a distribution.

## Layout

```
pom.xml                  the modules, the program's jtools.app.* properties (the rest: jtools-parent)
jtools.conf              what the devkit's scripts know of this project, and the devkit's version
externals.conf           the externals' versions and URLs
scripts/, .githooks/     the devkit's (jtools sync refreshes them): scripts/linux/ for Linux, scripts/windows/ for Windows;
                         their jtools and jtools.bat, which fetch the devkit, are yours
doc/ARCHITECTURE.md      the modules, and where a new feature goes
core/      JTests: the chat (guide/), the workbench (workbench/), the steps (step/), the prompts (prompt/),
           the test and suite writers (script/), the ports (port/)
browser/   PlaywrightBrowser: the guided browser, the login form, the highlight, the DOM read
model/     ModelCatalogue: Ollama or an OpenAI-compatible server, Claude
runner/    JUnitTestExecutor: the tests compiled and run in a JVM of their own (JUnitChildRunner)
api/       JTestsApi, GuideApi, WorkbenchApi: the HTTP API over core
frontend/  the Angular page: chat/, tests/, suites/, runs/, sites/, model/ (src/app/api.service.ts: the API's mirror)
app/       Launcher: the program, its --browser, --headless and --workspace
```

## Licence

Apache License 2.0 — see [LICENSE](LICENSE); [NOTICE](NOTICE) records the third-party terms: Playwright for Java,
Anthropic's Java SDK and their dependencies (Apache License 2.0, MIT), JUnit (Eclipse Public License 2.0).
Copyright 2026 jtools.org. Every Java source carries the licence's header, written by `license-maven-plugin` as the
sources are built. The tests JTests writes are yours, under the terms you choose.
