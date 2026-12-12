# JTests — building from source

How the project is built, packaged and laid out. [ARCHITECTURE.md](ARCHITECTURE.md) says where a feature goes.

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
doc/       USER-GUIDE.md (each mode and view, the workspace, export and import, the options), BUILDING.md (this
           page), ARCHITECTURE.md (the modules, the API, where a feature goes), COMPONENTS.md (what a distribution and
           a model pack carry), MODELS.md (the models to download, and their import), PRACTICE-SITES.md (sites to try
           JTests on)
```
