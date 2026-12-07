# JTests

**A workbench that writes, demonstrates and runs browser tests for web sites from plain-language descriptions.** A
language model guides a real browser, step by step, and JTests checks every step it proposes. The tests it writes are
plain JUnit 5 and Playwright for Java code, portable enough to validate any environment, production included. Mind
the tests that change data there.

It works in three modes:

- **Build**: say what a test should do (*“add the backpack to the cart and check the cart shows 1”*). JTests opens the
  site in a browser it drives and logs in: the login is step 1. The model proposes one step at a time, highlighted in
  the window, and you say **Do it** or **Not this one**. After each step, the model proposes its **expected result**,
  which JTests checks on the page. You save the plan as a test, and edit it later: reorder, explain, delete.
- **Demo**: shows a saved test in the browser, **one step per Next**, each step highlighted with its explanation and
  its expected result checked. It is a way to show a person how to do it.
- **Test**: runs the test as its JUnit class in a JVM of its own, as CI would, **one result per step**. A failure
  leaves a screenshot of the page and a **bug report** in Markdown: passed or not, the failing step, what was
  expected and what happened, the steps to reproduce, the stack trace, the site and the browser.

JTests also lists your tests with their last result, groups them into suites, and follows each run live.

![The chat: a step proposed, highlighted in the browser it drives](doc/images/chat.png)

The chat can also **read the page's DOM** and have the model **analyse the page**, from a screenshot or from that
DOM: *“is anything wrong on this form?”*

## Download

The releases are on [the Releases page](https://github.com/j4ckk0/JTests/releases). Each archive is a folder to
unpack and run, with nothing to install: it carries its own Java runtime and the Node.js Playwright runs on
([doc/COMPONENTS.md](doc/COMPONENTS.md) says what each part is for, and under which licence).

### Which version?

| Archive | Size | Language model |
|---|---|---|
| `jtests-1.0.0-<platform>` | about 140 MB | one you choose in it: Ollama or an OpenAI-compatible server on your computer or network, or Claude |
| `jtests-1.0.0-<platform>-with-model` | about 1.8 GB | the same, plus an **integrated model**, Qwen3-1.7B, run by llama.cpp on your computer: it works at once, with nothing leaving the computer |

The integrated model is small and runs on the processor. It needs about 2 GB of free memory, and up to a few minutes
to load the first time. It reads at most 20,000 characters of a page, does not read screenshots, and guides simple
flows. A larger model (`qwen2.5:7b` or more in Ollama, or Claude) guides better.

Platforms: **Linux** (x64), **Windows** (x64), **macOS** (Apple silicon).

### Requirements

**Google Chrome or Microsoft Edge**, installed in its usual place. JTests drives it, Chrome if both are there, and
installs nothing in it: no extension, no change to your profile (Playwright starts it with a profile of its own).

- **Linux**: `/opt/google/chrome` or `/opt/microsoft/msedge`. A snap, Flatpak or distribution Chromium is not found.
- **Windows**: Program Files, or your user's AppData.
- **macOS**: `/Applications`.

## Install and start

1. Unpack the archive.
2. Start JTests:
   - **Linux or macOS**: `./jtests.sh`.
   - **Windows**: `JTests.exe` (no console) or `jtests.bat` (with one).
3. Your browser opens JTests' page at `http://127.0.0.1:8096/`. JTests stops 15 seconds after its last page is
   closed; `--keep-alive` keeps it running.

The archives are not signed. Windows may warn about `JTests.exe` (*More info ▸ Run anyway*), and macOS may refuse to
open what was downloaded until you clear its quarantine: `xattr -dr com.apple.quarantine jtests-1.0.0`.

## First steps

1. **Sites ▸ Add a site**: a name and its address.
2. In the bar above every view, click **No login** and give the site's login *for this session*.
3. **Language model**: in a with-model version, the integrated one is already chosen. Otherwise choose Ollama, a
   server, or Claude.
4. **Chat ▸ Build ▸ Open the site**, then say what the test should do. For each step: *Do it*, or *Not this one*
   (with why: the model is told). After each step, its expected result: *Check it*, or *Skip*. Name the test and
   **Save as test**.
5. **Chat ▸ Demo**: choose the test, then **Next** for each step. **Chat ▸ Test**: run it, then read its run and its
   **bug report**.
6. **Tests**: choose tests and **Run** them, with *watch the browser* to see them; a test's page edits its plan. **Runs**
   follows each run live: each step as it ends, a failure's message, trace and screenshot, and the report.
7. **Suites**: pick tests, put them in order, and save the suite; run it like a test.

No application of your own to try it on? [doc/PRACTICE-SITES.md](doc/PRACTICE-SITES.md) lists sites made for
practising test automation, and the small shop the project's tests drive, which a clone serves on your computer.

![The suites: tests picked and ordered](doc/images/suites.png)

| View | What you do there |
|---|---|
| **Chat** | **Build**: open the site and write a test step by step, each step with its expected result; *Do the steps without asking* runs them one after the other, *Replay* plays them again, *New chat* starts over. Switch the message to *ask about the page* (screenshot or DOM) to question the model about it; *Read it* shows the page's DOM. **Demo**: a saved test shown one step per *Next*. **Test**: a saved test run, then its run and report. |
| **Tests** | The site's tests, their checks, their last result. Choose some to *Run*, *Make a suite of them*, or *Delete*. A test's page edits its plan (reorder, explain, delete a step, drop an expected result) and shows its Java source, with Copy and Download. |
| **Suites** | A suite: a name (a Java class), a title, tests picked and ordered. *Save*, *Run*, *Delete*; its JUnit class is shown. |
| **Runs** | Each run, live: each step's result as it ends, a failure's message, trace and screenshot, the output, the bug report (Markdown); *Stop* while under way. |
| **Sites** | Add a site, change or remove it, give or forget its login for the session. |
| **Language model** | The integrated model (with-model versions: nothing to set); Ollama (its address and a model); a server (its address, model and key); or Claude (`claude-opus-5-5`, your API key). |

![A failed run: the test's message and trace](doc/images/run.png)

## Choosing a language model

| Model | What it needs | Where what it reads goes | Screenshots |
|---|---|---|---|
| **The integrated one** (with-model versions) | nothing | stays on your computer | no |
| **Ollama** | Ollama running, and a model pulled (`ollama pull qwen2.5:7b`) | your computer | with a vision model (`llama3.2-vision`, `qwen2.5vl`) |
| **An OpenAI-compatible server** (vLLM, llama.cpp, LM Studio…) | its address, a model, a key if it asks one | that server: your network, or the internet if its address is there | if the model reads images |
| **Claude** | an API key (typed, or `ANTHROPIC_API_KEY`) | Anthropic | yes |

## Your data

- **Each site's login** stays in JTests' memory while it runs: it is never written to disk, never logged, never put
  in a model's prompt or in a test (a test reads it from its environment). You give it again each time JTests
  starts. Wherever it appears in a page, a DOM or an error, it is replaced by `{{username}}` or `{{password}}` before
  anything leaves the browser JTests drives. A screenshot cannot be scrubbed: what the window shows, the model sees.
- **What the model is sent**: your request; the page's title, address and accessibility tree; the steps done; the
  reasons you give with *Not this one*; and, when you ask, the page's DOM or a screenshot. The table above says where
  it goes. A Claude API key stays in memory only (or is read from `ANTHROPIC_API_KEY`).
- **What JTests keeps**: the sites and tests in its workspace (below; never a login); your choice of model —
  provider, address, model, never the key — in your Java user preferences (`org/jtools/jtests/model`); its log in
  `~/.jtests/logs/`; the port and its other settings in `jtests.ini` beside the program and in the *Settings* menu.
- **Nothing is installed** in the site you test, nor in the browser: JTests reads the DOM and does the steps through
  the browser's own debugging connection (Playwright). The only thing it adds to a page is a step's highlight, an
  overlay it removes before the page is read or acted on.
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
sites/<site>/tests/<Name>.json   what JTests knows of a test: its request, when, its checks
sites/<site>/suites/<Name>.json  a suite: its title, its tests in order — its .java is written from it
sites/<site>/runs/<id>.json      each run: its results, the end of its output — scrubbed of the login
```

### Running the saved tests elsewhere

A saved test is a plain JUnit 5 class for Playwright for Java: it runs in your own build too, with JUnit 5 and
`com.microsoft.playwright:playwright` on the classpath. Its environment:

| Variable | What |
|---|---|
| `JTESTS_USERNAME`, `JTESTS_PASSWORD` | the site's login, for a test that logs in |
| `JTESTS_HEADLESS=false` | shows the browser (it runs without a window by default) |
| `JTESTS_SLOW_MO=500` | milliseconds between actions, to watch it |
| `JTESTS_BROWSER_CHANNEL=chrome` (or `msedge`) | this computer's Chrome or Edge, rather than Playwright's Chromium |

## Command-line options

`./jtests.sh --help` (or `jtests.bat --help`) lists them all:

| Option | What |
|---|---|
| `--workspace DIR` | the folder of the sites and their tests (default `~/.jtests/workspace`) |
| `--browser chrome\|msedge` | the browser guides and tests run in (default: Chrome if installed, else Edge) |
| `--headless` | guides without a browser window |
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
 │ site · login ·   │────▶ │ api ─▶ core: the chat (GuideSession)      │──────────▶ │ the site under test │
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
   most. The step is highlighted; you agree; it is done — a check is verified there and then.
3. **The test** is written by JTests from the steps done, never by the model: a JUnit 5 class with a fresh browser
   context, the login as the guide did it (then checked gone), the steps, and the checks as Playwright assertions. It
   is compiled when saved, and refused if it does not compile.
4. **A run** compiles the tests (or the suite) with JTests' own javac and runs them in a JVM of their own on the JUnit
   Platform, the site's login in its environment; each result comes back as it ends. One run at a time; a run stopped
   is killed with its browser.

## Building from source

JTests is built on [JToolsFramework](https://github.com/j4ckk0/JToolsFramework) 1.7.1, from Maven Central. Everything
the build needs comes into `external/`, nothing from your machine: Linux (with `bash`, `curl`, `tar`, `unzip`) or
Windows 10 and later.

```bash
scripts/linux/setup.sh                 # external/: JDK 25, Maven, Node.js, each platform's jmods, Playwright's driver
                                       # and Chromium (for the project's own tests), each platform's Node.js for the
                                       # distributions (setup.local.sh) — once
scripts/linux/setup.sh --model         # also llama.cpp and Qwen3-1.7B (1.7 GB), for the with-model distributions
scripts/linux/build.sh                 # mvn clean package: app/target/jtests.jar, every test (Java and the page's)
scripts/linux/ci.sh                    # the same, quiet, the page's dependencies exactly as package-lock.json has them
scripts/linux/run.sh                   # build if needed, start, open the browser (--no-browser, --keep-alive…)
scripts/linux/stop.sh                  # stop the servers still running
scripts/linux/package.sh               # releases/jtests-<version>-linux.tar.gz, -windows.zip, -macos.tar.gz
scripts/linux/package.sh --with-model  # and the three -with-model archives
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
installed Chrome or Edge. The integrated model is looked for in `llm/` beside the jar (or the `jtests.llm` property).

**Packaging**: each distribution is JToolsFramework's — the jar, its launchers, a Java runtime jlink trims to the
modules JTests uses — remade with the Node.js of its platform and the licences of what it carries in `licences/`;
the with-model ones add `llm/`. What each holds is declared in `app/src/assembly/` (`base-*`: the program, its
runtime, Node.js, the licences; `llm-*`: the integrated model). The version is said once, as `<revision>` in
`pom.xml`, with its four-part form `jtools.app.windowsVersion` for the `.exe`.

## Project layout

```
core/      JTests: the chat (guide/), the workbench (workbench/), the steps (step/), the prompts (prompt/),
           the test and suite writers (script/), the ports (port/)
browser/   PlaywrightBrowser: the guided browser, the login form, the highlight, the DOM read, Chrome or Edge found
model/     ModelCatalogue: the integrated model (EmbeddedModel), Ollama or an OpenAI-compatible server, Claude
runner/    JUnitTestExecutor: the tests compiled and run in a JVM of their own (JUnitChildRunner)
api/       JTestsApi, GuideApi, WorkbenchApi: the HTTP API over core
frontend/  the Angular page: chat/, tests/, suites/, runs/, sites/, model/ (src/app/api.service.ts: the API's mirror)
app/       Launcher: the program; src/assembly: the distributions
doc/       ARCHITECTURE.md (the modules, the API, where a feature goes), COMPONENTS.md (what a distribution carries),
           PRACTICE-SITES.md (sites to try JTests on)
```

## Third-party software and trademarks

[NOTICE](NOTICE) lists every third-party component JTests carries, with its source and licence. Each distribution
holds their licence texts in `licences/`, `jre/legal/`, `node/LICENSE` and, with the model, `llm/`.

- **In `jtests.jar`**: Playwright for Java, Anthropic's Java SDK and their dependencies, under the Apache License 2.0
  or MIT; JUnit 5, to compile and run the saved tests, under the Eclipse Public License 2.0 (carried unmodified, its
  source at https://github.com/junit-team/junit5).
- **Beside it**: a Java runtime (Eclipse Temurin, GPL v2 with the "Classpath" exception) and Node.js (MIT); in the
  with-model versions, llama.cpp (MIT) and Qwen3-1.7B (Apache License 2.0).

This is not legal advice: for a commercial distribution, have a lawyer read the terms.

Playwright, Claude, Google Chrome, Microsoft Edge, Ollama, Qwen, Node.js and the other product names here are
trademarks of their respective owners. JTests is not affiliated with, nor endorsed by, any of them.

## Licence

Apache License 2.0 — see [LICENSE](LICENSE). Copyright 2026 jtools.org. Every Java source carries the licence's
header, written by `license-maven-plugin` as the sources are built. The tests JTests writes for you are yours, under
the terms you choose.
