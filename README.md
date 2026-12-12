# JTests

**A workbench that writes, demonstrates and runs browser tests for web sites from plain-language descriptions.** A
language model guides a real browser, step by step, and JTests checks every step it proposes. The tests it writes are
plain JUnit 5 and Playwright for Java code, portable enough to validate any environment, production included. Mind
the tests that change data there.

It works in three modes, from one page, **Build**:

- **Build**: choose the site and a test, or create one, then say in the chat what it should do: *“add the backpack to
  the cart”*. Each line, or numbered item, of a message adds **one step**: an action the model finds on the page, and
  its **expected result**, which JTests checks there. JTests works out of sight and says what it does: it opens the
  site (step 1) and logs in (step 2), and before adding a step it plays the test's steps again from the start. Change
  the steps in the chat (*remove step 3*, *move step 4 before step 3*, *change step 3: click the cart*, *rename step
  3: …*, *log in by hand*) or with a step's buttons. *Stop* stops at once. Each step is saved as it is added.
- **Demo**: plays the test in a browser window from its start, at once, 4 s before each step: the login typed, a
  pointer going to each element, each step highlighted with its explanation, then done and its expected result
  checked. **Pause**, then **Next**, goes one step at a time; **Play all** goes on. It is a way to show a person how to
  do it.
- **Test**: runs the test as its JUnit class in a JVM of its own, as CI would — quickly, without highlights —, **one
  result per step**. A failure
  leaves a screenshot of the page and a **bug report** in Markdown: passed or not, the failing step, what was
  expected and what happened, the steps to reproduce, the stack trace, the site and the browser.

**Analyse the site** maps a site once, for the model to know its pages: JTests logs in out of sight with the login
given for the session, follows the site's links — never a button, a form, nor a link like *Log out*, *Reset* or
*Delete* — and writes the site's `site.md`: each page, what it shows, where its links lead; then the language model
says what each page is for and what people call it (*products*, *catalogue*…). At each step the model gets the part
of the map that matters, with your **notes** on the site; against a map that reached every page, an address the site
does not have is refused.

![Build: the site and its map, the test, the chat that built it, and its actions](doc/images/build.png)

JTests also lists your tests with their last result, groups them into suites, and follows each run live.

## Download

The releases are on [the Releases page](https://github.com/j4ckk0/JTests/releases). Each archive is a folder to
unpack and run, with nothing to install: it carries its own Java runtime and the Node.js Playwright runs on
([doc/COMPONENTS.md](doc/COMPONENTS.md) says what each part is for, and under which licence).

### Which version?

| Archive | Size | What it is |
|---|---|---|
| `jtests-<version>-<platform>` (`.tar.gz`, `.zip`) | about 150 MB | JTests. Its language model is one you choose in it: Ollama or an OpenAI-compatible server on your computer or network, or Claude — or an integrated one, imported from a model pack |
| `jtests-<version>-model-qwen3-1.7b-<platform>` | about 1.8 GB | a **model pack**, downloaded apart if you want it: Qwen3-1.7B and llama.cpp, which runs it on your computer, with nothing leaving it. Import it in JTests: *File ▸ Import a model…*. **Not published yet**: the web page llama.cpp's server carries is built from libraries whose notices a pack must carry first ([doc/MODELS.md](doc/MODELS.md)) |

The integrated model is small and runs on the processor. It needs about 2 GB of free memory, and up to a few minutes
to load the first time. It reads at most 20,000 characters of a page, does not read screenshots, and guides simple
flows. A larger model (Qwen3-4B or more in Ollama, or Claude: [doc/MODELS.md](doc/MODELS.md)) guides better. A 1.2.0
`-with-model` distribution keeps working; a model pack brings the same model to any JTests.

Platforms: **Linux** (x64), **Windows** (x64).

### Requirements

**Google Chrome or Microsoft Edge**, installed in its usual place. JTests drives it, Chrome if both are there, and
installs nothing in it: no extension, no change to your profile (Playwright starts it with a profile of its own).

- **Linux**: `/opt/google/chrome` or `/opt/microsoft/msedge`. A snap, Flatpak or distribution Chromium is not found.
- **Windows**: Program Files, or your user's AppData.

## Install and start

1. Unpack the archive.
2. Start JTests:
   - **Linux**: `./jtests.sh`.
   - **Windows**: `JTests.exe` (no console) or `jtests.bat` (with one).
3. Your browser opens JTests' page at `http://127.0.0.1:8096/`. JTests stops 15 seconds after its last page is
   closed; `--keep-alive` keeps it running.

The archives are not signed: Windows may warn about `JTests.exe` (*More info ▸ Run anyway*).

## First steps

1. **Sites ▸ + New site**: a name and its address.
2. In the bar above every view, click **No login** and give the site's login *for this session*.
3. **Language model**: choose Ollama, a server, or Claude; or, once model packs are published, *File ▸ Import a
   model…* and *Use it*. A JTests started with no model chosen, and an integrated model there, uses it.
4. **Build**: once per site, **Analyse the site**, for the model to know its pages. Then choose a test, or create
   one (a name such as *AddTheBackpack*), and say in the chat what it should do, a step per line.
5. Beside the list of actions, **Demo** plays the test in a window (**Pause**, then **Next**, for one step at a time);
   **Test** runs it, then shows each step's result and its **bug report**.
6. **Tests**: check tests and **Run** them, with *watch* to see them; the test chosen edits its plan. **Runs**
   follows each run live: each step as it ends, a failure's message, trace and screenshot, and the report.
7. **Suites**: pick tests, put them in order, and save the suite; run it like a test.

No application of your own to try it on? [doc/PRACTICE-SITES.md](doc/PRACTICE-SITES.md) lists sites made for
practising test automation, and the small shop the project's tests drive, which a clone serves on your computer.

![The suites: the list, and beside it the suite chosen, its tests picked and ordered](doc/images/suites.png)

**Tests**, **Suites**, **Runs** and **Sites** show the same way: the list at the left — *+ New …* at its top, a filter
once it is long — and beside it what is chosen in it, at its own address (`/suites/Smoke`): its name and state, then
its actions, the main one first and *Delete* last, which asks again in the page before it deletes. Runs has neither *+
New* nor *Delete*: a run starts from *Run*, and *Stop* ends one under way.

| View | What you do there |
|---|---|
| **Build** | 1. The site: its login for the session, *Open the site* in a new tab, its map (*Analyse the site*). 2. The test: chosen, or created. 3. The chat: what the test should do, a step per line, or a change of its steps; JTests says what it does, and *Stop* stops it. 4. The actions: select one to edit, move, change or delete it; *Demo* and *Test*. |
| **Tests** | The site's tests, each with its last result; *+ New test* (built in Build). Check some to *Run* them, *Make a suite of them*, *Export…* or *Delete* them; *Import tests…* (as *File ▸ Import tests…*). The test chosen beside the list: *Run*, *Open in Build*, *Export…*, *Delete*; the suites that run it; its plan to edit (reorder, explain, delete a step, drop an expected result); its Java source, with Copy and Download. |
| **Suites** | The suites; *+ New suite* (a name, which the server checks as it is typed — a Java class —, a title, tests picked and ordered). The suite chosen beside the list: *Run*, *Export…* (its tests with it), *Delete*; its title and tests, *Save*; its JUnit class. |
| **Runs** | The runs, newest first, each with its result. The run chosen beside the list, live: each step's result as it ends, a failure's message, trace and screenshot, the output, the bug report (Markdown); *Stop* while under way. |
| **Sites** | The sites, the one in use marked; *+ New site*. The site chosen beside the list: *Use this site*, *Open the site*, *Delete*; its name and address; its login for the session (give, change or forget it); its map — analyse it, and *See it*: the pages and your notes for the model. |
| **Language model** | An integrated model — *Import a model…* (a model pack, or a GGUF file of your own, by its path on this computer), then *Use it* or *Delete* —; Ollama (its address and a model); a server (its address, model and key); or Claude (`claude-opus-5-5`, your API key). |

![A run beside the list of runs: each step's result; for a step that failed, why, and the page when it failed](doc/images/run.png)

## Choosing a language model

Where to download one, and which suits your computer: [doc/MODELS.md](doc/MODELS.md), also under *Help ▸ Language
models to download…*.

| Model | What it needs | Where what it reads goes |
|---|---|---|
| **An integrated one** (a model pack, imported) | the pack, or a GGUF model and a pack's llama.cpp | stays on your computer |
| **Ollama** | Ollama running, and a model pulled (`ollama pull qwen3:1.7b`); on a computer without a graphics card, qwen3:1.7b answers within JTests' 3-minute limit, qwen3:4b may not | your computer |
| **An OpenAI-compatible server** (vLLM, llama.cpp, LM Studio…) | its address, a model, a key if it asks one | that server: your network, or the internet if its address is there |
| **Claude** | an API key (typed, or `ANTHROPIC_API_KEY`) | Anthropic |

**Importing a model**: *File ▸ Import a model…* (or *Import a model…* in *Language model*) takes a file of this computer by its path, typed or found
with *Browse…* — JTests reads it from the disk, never through the page:

- a **model pack** (`.tar.gz` on Linux, `.zip` on Windows): checked before anything is kept — made for this platform,
  each file against the SHA-256 its manifest gives —, then unpacked into `~/.jtests/llm/` with its licences;
- a **GGUF model** (`.gguf`) of your own, Qwen3-4B for instance: checked to be one, copied into
  `~/.jtests/llm/models/`, and run on the llama.cpp a pack brought — import a pack first. Use only a model whose
  licence allows your use: JTests does not check it.

The import shows how far it is, and *Cancel* stops it, nothing kept. The models imported are listed under *The
integrated model*, to *Use it* or *Delete*. [doc/MODELS.md](doc/MODELS.md) says more.

## Your data

- **Each site's login** stays in JTests' memory while it runs: it is never written to disk, never logged, never put
  in a model's prompt or in a test (a test reads it from its environment). You give it again each time JTests
  starts. Wherever it appears in a page, a DOM or an error, it is replaced by `{{username}}` or `{{password}}` before
  anything leaves the browser JTests drives.
- **What the model is sent**: what you ask; the steps done; the page's title, address and accessibility tree, and the
  elements a step can act on; the part of the site's map that matters, with your notes. To name a site's pages: what
  its analysis kept of each (address, title, headings, buttons and fields, links). The table above says where it
  goes. A Claude API key stays in memory only (or is read from `ANTHROPIC_API_KEY`).
- **What JTests keeps**: the sites, their maps (`site.md`) and tests in its workspace (below; never a login); your choice of model —
  provider, address, model, never the key — in your Java user preferences (`org/jtools/jtests/model`); its log in
  `~/.jtests/logs/`; the port and its other settings in `jtests.ini` beside the program and in the *Settings* menu;
  the ready-to-run suites you export in `~/.jtests/exports/` (`exports/` beside the `--workspace` given), never a
  login; the models you import, with their licences, in `~/.jtests/llm/` (`llm/` beside the `--workspace` given).
- **Nothing is installed** in the site you test, nor in the browser: JTests reads the DOM and does the steps through
  the browser's own debugging connection (Playwright). The only things it adds to a page are a step's highlight and,
  in a demo, a drawn pointer: overlays the clicks go through, the highlight removed before the page is read.
- **This computer only**: JTests answers `127.0.0.1` alone. `--host 0.0.0.0` would let anyone who can reach the port
  drive the browser with this session's logins and run tests on your computer: keep the default.
- **Your right to automate**: test only sites you are entitled to use this way — read their terms of use. Some
  forbid automated access.

## The workspace

The sites and their tests are kept in `~/.jtests/workspace` (`--workspace DIR` for another folder), shown in
*Sites*:

```
sites.json                       the sites: name, address — never a login
sites/<site>/java/<Name>.java    the tests and the suites: what is shown, and what runs (edit them by hand if you wish)
sites/<site>/tests/<Name>.json   a test's plan: its steps, each with its expected result, and its request
sites/<site>/site.md             the site's map, with your notes for the model — yours to read and to write in
sites/<site>/suites/<Name>.json  a suite: its title, its tests in order — its .java is written from it
sites/<site>/runs/<id>.json      each run: its results, the end of its output — scrubbed of the login
sites/<site>/runs/<id>/          a run's screenshots, one per failed step
```

### Running the saved tests elsewhere

A saved test is a plain JUnit 5 class for Playwright for Java: it runs in your own build too, with JUnit 5 and
`com.microsoft.playwright:playwright` on the classpath. Its environment:

| Variable | What |
|---|---|
| `JTESTS_SITE_URL=https://test.example.com/` | the site's address: the test opens it, and goes to each of the site's pages at its path there (by default, the address it was made with) |
| `JTESTS_USERNAME`, `JTESTS_PASSWORD` | the site's login, for a test that logs in |
| `JTESTS_HEADLESS=false` | shows the browser (it runs without a window by default) |
| `JTESTS_SLOW_MO=500` | milliseconds between actions, to watch it |
| `JTESTS_BROWSER_CHANNEL=chrome` (or `msedge`) | this computer's Chrome or Edge, rather than Playwright's Chromium |

**In another environment** — the same site at another address, staging then test then production —, the tests go
where the site is. In JTests, that is the address *Sites* gives: change it, and Build, Demo and the runs follow it; a
test JTests wrote is written again for it before its next run (one written or edited by hand, or saved without its plan,
is left as it is, with the address in its code).
To move a workspace, copy its folder (or point `--workspace` at it), set the site's address in *Sites*, and give the
site's login for the session; the site's map serves again once the site is analysed at its new address. Outside
JTests, set `JTESTS_SITE_URL`.

### Export and import

**File ▸ Export tests…** opens the export: the site's suites and tests, those chosen in the view you are on ticked
— the tests checked in **Tests**, the test or suite shown —, and the format. **Export…** in **Tests**, a test's page and
**Suites** opens it too. A suite's tests go with it:

| Format | What it holds | For |
|---|---|---|
| **JTests file** (`<site>-tests.jtests.json`) | readable JSON: the site's name and address (never its login); each test JTests wrote and nobody edited as its plan, any other (written or edited by hand, or saved without its plan) as its Java; the suites | another JTests: another computer, another site, another environment |
| **Maven project** (`<site>-tests-maven.zip`) | `pom.xml`, the tests' and suites' Java in `src/test/java`, a README | IntelliJ IDEA, Eclipse, `mvn test`, a build server |
| **Gradle project** (`<site>-tests-gradle.zip`) | `settings.gradle.kts`, `build.gradle.kts`, the same sources and README; no Gradle wrapper (IntelliJ IDEA and Eclipse bring their own Gradle) | the same, with Gradle |
| **Playwright Test project (TypeScript)** (`<site>-tests-playwright.zip`) | `package.json`, `playwright.config.ts` (a project per suite, one for the tests no suite holds), each test as `tests/<Name>.spec.ts` written from its plan, a README | `npx playwright test`, in Node.js 20 or later |
| **Ready-to-run suite (this computer's platform)** (`<site>-<suite, test or tests>-linux.tar.gz`, `-windows.zip`) | the tests and suites compiled, with what runs them: a Java runtime, Node.js, JTests' runner (with Playwright for Java and JUnit), their licences, `run-tests.sh` or `run-tests.bat`, a README | a computer, or a CI job, with nothing installed but Chrome or Edge |

A project names JUnit and Playwright for Java at the versions JTests compiles the tests with, and holds neither a
library (Maven or Gradle downloads them, and Playwright its browsers) nor a login: its README lists the environment
the tests read. Its tests JTests wrote are written first for the site's address as *Sites* gives it, as before a run.

**A Playwright Test project** holds the tests in TypeScript, for Playwright Test (`@playwright/test`, at the minor
version of the Playwright JTests drives): each test JTests wrote from its plan is written again as a spec, step for step — one
test per step, run in order, a step that does not pass skipping those after it and leaving a screenshot in the report.
It reads the same environment as the Java tests, but for `JTESTS_REPORT_DIR`: its screenshots go to Playwright's
report (`npx playwright show-report`). A test with no plan that says what it does — Java written or edited by
hand — cannot be written in TypeScript: JTests refuses the export and names it; leave it out, or export a Maven or
Gradle project. `npm install`, then `npx playwright test` runs each test once, `npx playwright test --project=<suite>` a
suite; a suite's tests run in their files' alphabetical order, not the suite's.

**A ready-to-run suite** needs no Java, Maven nor IDE: unpack it and run `./run-tests.sh` (Linux) or `run-tests.bat`
(Windows). It prints each step's result as it ends (`✓ 3. Open the orders`, `✗ 5. Save the order — why`), the
totals, writes `reports/report.md` beside the screenshots of the failed steps, and exits 0 when every test passed, 1
otherwise — what a CI job needs. `JTESTS_SITE_URL` points it at another environment, `JTESTS_USERNAME` and
`JTESTS_PASSWORD` give the login (it holds none), `JTESTS_HEADLESS=false` shows the browser; it drives the Chrome
installed, else Edge, or the one `JTESTS_BROWSER_CHANNEL` names. It carries this JTests' own runtime and Node.js, so
it is made for the platform JTests runs on — Linux x64 or Windows x64 —, and weighs about as much as a distribution,
150 MB (200 MB from a source build, whose runtime is the whole JDK). Writing it takes up to a minute: JTests
writes it into `~/.jtests/exports/`, beside the workspace, says where, and the browser downloads it. From a source
build, the licences it carries are those the build collects (`app/target/dist/licences`); JTests refuses to make one
when a part or its licence is missing.

**File ▸ Import tests…** (or **Import tests…** in **Tests**) brings a JTests file into the site chosen in the bar. A preview first: each test, new or
already on the site; each suite; the tests that are Java written by hand. Then your choices: replace what the site has
under the same names, or keep it; and Java written by hand is imported only if you tick that you trust where the file
comes from — it runs on this computer when its test runs. A test's plan is checked as a model's answer is, moved onto
the site's address, and JTests writes its Java; a suite is written from its list, and left out when it holds a test
neither in the file nor on the site. A file JTests cannot read is refused whole, nothing imported.

**To move tests to another environment**: export a JTests file, add the site at its other address in *Sites* (in
this JTests or another), and import the file into it: the tests go to the new address.

## Command-line options

`./jtests.sh --help` (or `jtests.bat --help`) lists them all:

| Option | What |
|---|---|
| `--workspace DIR` | the folder of the sites and their tests (default `~/.jtests/workspace`) |
| `--browser chrome\|msedge` | the browser guides and tests run in (default: Chrome if installed, else Edge) |
| `--headless` | never opens a browser window, not even for a demo or a login by hand |
| `--port N` | the port of JTests' page (default 8096, or `jtests.ini`'s) |
| `--no-browser` | starts without opening JTests' page; it then runs until stopped |
| `--keep-alive` | keeps running once the last page is closed |
| `--log-level LEVEL`, `--verbose`, `--log-file FILE` | the log |
| `--lang en\|fr` | the language of JTests' own messages |
| `--host H` | the address it answers on — see *Your data* before changing it |

## How it works

```
 JTests' page               the program (Java)                              the browser it drives (Chrome, Edge)
 ┌──────────────────┐ HTTP ┌───────────────────────────────────────────┐ Playwright ┌─────────────────────┐
 │ site · login ·   │────▶ │ api ─▶ core: the chat (BuildSession)      │──────────▶ │ the site under test │
 │ chat · tests ·   │ JSON │              the workbench: sites, tests, │            └─────────────────────┘
 │ suites · runs ·  │      │              suites, runs (Workspace)     │
 │ model            │      │ model: integrated (llama.cpp) · Ollama ·  │  a JVM of its own per run:
 └──────────────────┘      │        a server · Claude                  │   the tests, on the JUnit Platform
                           │ runner: javac, then JUnit ────────────────────▶
                           └───────────────────────────────────────────┘
```

1. **Log in**: JTests finds the login form — a password field, the login field of its form, on one page or two, and
   the button that sends them. Single sign-on, a second factor or a captcha it cannot pass: you log in by hand in
   the window, then press *I am logged in*.
2. **One step at a time**: the page is read as its accessibility tree (Playwright's ARIA snapshot). The model answers
   with one step as JSON, from a **closed set**: click, fill, select, tick, untick, press, hover, navigate, and the
   checks expect_visible and expect_text — or done. JTests checks it: an action of the set, an element the page has
   exactly once, a URL of the site's own origin. A refused answer is asked again with the reason, three times at
   most. The step is done out of sight, its expected result asked for and checked there, and the test saved.
3. **The test** is written by JTests from the steps done, never by the model: a JUnit 5 class with a fresh browser
   context, the login as the guide did it (then checked gone), the steps, and the checks as Playwright assertions. It
   is compiled when saved, and refused if it does not compile.
4. **A run** compiles the tests (or the suite) with JTests' own javac and runs them in a JVM of their own on the JUnit
   Platform, the site's address and login in its environment; each result comes back as it ends. One run at a time; a run stopped
   is killed with its browser.

## Building from source

JTests is built on [JToolsFramework](https://github.com/j4ckk0/JToolsFramework) 1.7.1, from Maven Central. Everything
the build needs comes into `external/`, nothing from your machine: Linux (with `bash`, `curl`, `tar`, `unzip`) or
Windows 10 and later.

```bash
scripts/linux/setup.sh                 # external/: JDK 25, Maven, Node.js, each platform's jmods, Playwright's driver
                                       # and Chromium (for the project's own tests), each platform's Node.js for the
                                       # distributions (setup.local.sh) — once
scripts/linux/setup.sh --model         # also llama.cpp and Qwen3-1.7B (1.8 GB), for the model packs
scripts/linux/build.sh                 # mvn clean package: app/target/jtests.jar, every test (Java and the page's)
scripts/linux/ci.sh                    # the same, quiet, the page's dependencies exactly as package-lock.json has them
scripts/linux/run.sh                   # build if needed, start, open the browser (--no-browser, --keep-alive…)
scripts/linux/stop.sh                  # stop the servers still running
scripts/linux/package.sh               # releases/jtests-<version>-linux.tar.gz, -windows.zip
scripts/linux/package.sh --with-model  # and the two model packs, -model-qwen3-1.7b-linux.tar.gz, -windows.zip
```

On Windows the same scripts end in `.bat`; the distributions are built on Linux (their unpacking uses GNU `tar`).
`git config core.hooksPath .githooks` runs the CI before every push. From a build of the project, the guides use
Playwright's Chromium (`external/playwright/browsers`) unless `--browser` names Chrome or Edge.

**The page alone, live-reloaded**: start the server (`scripts/linux/run.sh --no-browser`), then `cd frontend && npm
start` serves the page on `http://localhost:4200/`, sending `/api` to the server (`frontend/proxy.conf.json`).

| `external/` | What it is |
|---|---|
| `jdk/`, `maven/`, `node/` | the build's JDK 25, Maven and Node.js (the page's build) |
| `jdk-linux.tar.gz`, `jmods-*` | the JDK archive whose jlink links the distributions' runtimes, and each platform's jmods |
| `playwright/package/` | Playwright's driver (playwright-core), unpacked from the `driver` jar `externals.conf` names (`PLAYWRIGHT_DRIVER`) |
| `playwright/browsers/` | the Chromium that driver drives, for the project's own tests (about 700 MB); never in a distribution |
| `dist/` | what the distributions carry: each platform's Node.js; with `--model`, llama.cpp for each platform, `model.gguf` (checked against `MODEL_SHA256`) and the two licences |

The program finds Playwright's Node.js and browsers in `external/` above its working folder or its jar (or where the
system properties `jtests.node` and `jtests.browsers` say); in a distribution, `node/` beside `jtests.jar`, and the
installed Chrome or Edge. The integrated models are looked for in JTests' data folder, `llm/` beside the workspace
(`~/.jtests/llm`: what an import writes), and in `llm/` beside the jar (or the `jtests.llm` property), where a 1.2.0
with-model distribution carries its own.

**Packaging**: each distribution is JToolsFramework's — the jar, its launchers, a Java runtime jlink trims to the
modules JTests uses — remade with the Node.js of its platform and the licences of what it carries in `licences/`.
A model pack is `llm/` alone: llama.cpp's server for the platform with the libraries it loads, the model, their
licences, and its manifest (`jtests-model-pack.json`: the platform, the model, llama.cpp's build, every file's
SHA-256), which `ModelPackBuild` writes and the import reads. What each holds is declared in `app/src/assembly/`
(`base-*`: the program, its runtime, Node.js, the licences; `model-pack-*`: a model pack); `-Djtests.releases=DIR`
writes the archives elsewhere than `releases/`. The version is said once, as `<revision>` in
`pom.xml`, with its four-part form `jtools.app.windowsVersion` for the `.exe`.

## Project layout

```
core/      JTests: Build (build/), the site maps (sitemap/), the workbench (workbench/), a test's plan
           (plan/), the steps (step/), the prompts (prompt/), the test and suite writers (script/), the integrated
           models and their import (integrated/), the ports (port/)
browser/   PlaywrightBrowser: the guided browser, the login form, the highlight, the demo's pointer, the page's
           elements and outline read, the DOM read, Chrome or Edge found
model/     ModelCatalogue: the integrated model (EmbeddedModel), Ollama or an OpenAI-compatible server, Claude
runner/    JUnitTestExecutor: the tests compiled and run in a JVM of their own (JUnitChildRunner); ConsoleRunner, a
           ready-to-run suite's main
api/       JTestsApi, BuildApi, WorkbenchApi: the HTTP API over core
frontend/  the Angular page: build/, tests/, suites/, runs/, sites/, model/ (src/app/api.service.ts: the API's mirror)
app/       Launcher: the program; ProgramFiles: what a ready-to-run suite carries of it; src/assembly: the
           distributions and the model packs
doc/       ARCHITECTURE.md (the modules, the API, where a feature goes), COMPONENTS.md (what a distribution and a
           model pack carry), MODELS.md (the models to download, and their import), PRACTICE-SITES.md (sites to try
           JTests on)
```

## Third-party software and trademarks

[NOTICE](NOTICE) lists every third-party component JTests carries, with its source and licence. Each distribution
holds their licence texts in `licences/`, `jre/legal/` and `node/LICENSE`; a model pack, its own beside what it holds.
In JTests, *Help ▸ Licences and third-party software…* opens NOTICE on GitHub, and *Help ▸ What JTests carries…*
[doc/COMPONENTS.md](doc/COMPONENTS.md), which says what each component is for, file by file.

- **In `jtests.jar`**: JToolsFramework, Playwright for Java, Anthropic's Java SDK and their dependencies, under the
  Apache License 2.0 or MIT; the page's Angular (MIT), RxJS (Apache License 2.0) and tslib (0BSD); JUnit 5, to compile and run the saved tests, under the Eclipse Public License 2.0 (carried unmodified, its
  source at https://github.com/junit-team/junit5).
- **Beside it**: a Java runtime (Eclipse Temurin, GPL v2 with the "Classpath" exception) and Node.js (MIT).
- **In a model pack**, downloaded apart: llama.cpp (MIT), with what its build compiles in — cpp-httplib and
  nlohmann/json (MIT), on Windows BoringSSL (Apache License 2.0) — and on Windows LLVM's OpenMP runtime (Apache License
  2.0 with LLVM Exceptions); Qwen3-1.7B (Apache License 2.0). A GGUF model you import of your own comes under its own
  terms, which JTests does not check.
- **In a ready-to-run suite** you export: the same `jtests.jar`, Java runtime and Node.js, with the same `NOTICE`,
  `licences/`, `jre/legal/` and `node/LICENSE` ([doc/COMPONENTS.md](doc/COMPONENTS.md)); no browser, no model.
- **Named by a project you export, not carried**: a Maven or Gradle project names JUnit 5 and Playwright for Java;
  a Playwright Test project names Playwright Test (`@playwright/test`, Apache License 2.0) and the types of
  Node.js (`@types/node`, MIT). Maven, Gradle or npm downloads them; the project's README lists them.

This is not legal advice: for a commercial distribution, have a lawyer read the terms.

Playwright, Claude, Google Chrome, Microsoft Edge, Ollama, Qwen, Node.js, npm, TypeScript, IntelliJ IDEA, Eclipse,
Maven, Gradle and the other product names here are trademarks of their respective owners. JTests is not affiliated with, nor endorsed by, any of them.

## Licence

Apache License 2.0 — see [LICENSE](LICENSE). Copyright 2026 jtools.org. Every Java source carries the licence's
header, written by `license-maven-plugin` as the sources are built. The tests JTests writes for you are yours, under
the terms you choose.
