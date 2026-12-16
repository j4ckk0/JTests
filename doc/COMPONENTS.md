# What a distribution carries, and why

A JTests distribution — `jtests-<version>-<platform>` — is a folder you unpack and run: nothing to install. Besides
JTests itself, it carries the programs JTests needs to run, each with its licence. This page says what each one is,
what JTests uses it for, where it sits in the folder, its licence and where its source is; then what the **integrated model** installs —
llama.cpp and a model, downloaded apart from their authors and imported in JTests. [NOTICE](../NOTICE) lists them too, with the
Java libraries inside `jtests.jar`.

| Folder | What | Why JTests needs it | Licence (its text) |
|---|---|---|---|
| `jtests.jar` | JTests and the Java libraries it uses | the program | Apache License 2.0 (`LICENSE`), the libraries' in `NOTICE` |
| `jre/` | a Java 25 runtime (Eclipse Temurin), trimmed to the modules JTests uses | runs `jtests.jar` | GPL v2 with the "Classpath" exception (`jre/legal/`) |
| `node/` | the Node.js executable, 24.21.0 | runs Playwright's driver | MIT, with what Node.js embeds (`node/LICENSE`) |

## The Java runtime — `jre/`

JTests is a Java program; the runtime runs it, so that nothing has to be installed on the computer. It is the JDK of
Eclipse Temurin (Adoptium), version 25.0.5, which `jlink` trims to the modules JTests uses (`jre/release` lists them):
among them `jdk.compiler`, with which JTests compiles the tests it saves before it runs them.

- **Licence**: the GNU General Public License, version 2, with the "Classpath" exception — the exception lets a
  program run on it under its own licence. The text is in `jre/legal/java.base/LICENSE` and `ASSEMBLY_EXCEPTION`;
  each module's notices, those of what it embeds (zlib, ICU…), are in `jre/legal/<module>/`.
- **Source**: https://github.com/adoptium/temurin25-binaries/releases/tag/jdk-25.0.5%2B8 and the OpenJDK sources
  it is built from. In JTests, *Help ▸ Embedded Java runtime…* names the runtime, its licence and its source too.

## Node.js — `node/`

**What it is for.** JTests drives the browser with **Playwright for Java**, and Playwright for Java is a client: the
part that drives the browser is **Playwright's driver**, a program written in JavaScript (playwright-core), which
`jtests.jar` carries. The Java library starts that driver with Node.js and speaks to it through a pipe; the driver
speaks to the browser through the browser's own debugging protocol. Without Node.js, no browser can be driven: not
the chat's, not the tests' when they run. Nothing else in JTests uses it.

- **What is carried**: the `node` executable alone (`node.exe` on Windows) — not npm, nothing installed with it,
  nothing written outside the folder. JTests gives the driver its path (`PLAYWRIGHT_NODEJS_PATH`), and the tests' own
  JVM the same; it never uses a Node.js installed on the computer.
- **Version**: 24.21.0 (an LTS line), for the distribution's platform: `linux-x64` or `win-x64`, as
  nodejs.org publishes them — the version the project's own builds and tests run Playwright's driver on.
- **Licence**: the MIT License. `node/LICENSE` is Node.js' own licence file, whole: it holds the licences of what
  Node.js embeds — V8, ICU, libuv, OpenSSL (Apache License 2.0), zlib, undici and the others.
- **Source**: https://nodejs.org/dist/v24.21.0/ (`node-v24.21.0.tar.gz`), and https://github.com/nodejs/node at
  the tag `v24.21.0`.
- **Why it is not Playwright's own**: Playwright for Java can bring Node.js itself, in its `driver-bundle` jar — one
  Node.js for every platform, 230 MB in each distribution. JTests leaves it out and carries the one Node.js its
  platform needs.

## What the integrated model installs — llama.cpp and a model

**What it is for.** In Build, a language model reads the page and finds each step of a test; it also says what a
site's pages are for, when the site is analysed. The integrated model is one JTests runs itself, so that nothing
leaves the computer: llama.cpp, which runs a model on the processor, and a GGUF model, Qwen3-1.7B for instance. It is
a small model: it guides simple flows, answers in seconds to a minute, and does not read screenshots — a larger model
(Ollama, a server, Claude) guides better. The distributions carry neither: the user downloads llama.cpp's release
archive and the model from their authors and imports them (*File ▸ Import a model…*), which unpacks them into JTests'
data folder, `~/.jtests/llm/` ([MODELS.md](MODELS.md)). Of llama.cpp's archive, JTests unpacks what a model pack
carried, below, with the licence texts it carries for it (`LICENSE`, `LICENSE-cpp-httplib`, `LICENSE-jsonhpp`,
`LICENSE-BoringSSL`), and writes the manifest. JTests publishes no pack: llama.cpp's server also carries a web page
built from JavaScript libraries (svelte, mermaid, KaTeX, DOMPurify, highlight.js, pdf.js…), and ggml's CPU libraries
Mozilla's llamafile code, whose notices a pack would have to carry. The table below says what a pack built from this
repository carries.

A pack is the folder `llm/`, each file of it named, with its SHA-256, in its manifest:

| Path in `llm/` | What | Licence (its text) |
|---|---|---|
| `jtests-model-pack.json` | the manifest: what the pack is, its platform, the model, llama.cpp's build, the sources, every file's SHA-256 and the libraries' links | — |
| `llama-server` (`llama-server.exe`), `libllama-server-impl.so`, `libllama-common.so*`, `libllama.so*`, `libmtmd.so*`, `libggml.so*`, `libggml-base.so*`, `libggml-cpu-*.so` (Windows: `llama-server-impl.dll`, `llama-common.dll`, `llama.dll`, `mtmd.dll`, `ggml.dll`, `ggml-base.dll`, `ggml-cpu-*.dll`) | llama.cpp's server, b10896, and the libraries it loads — ggml's CPU back ends among them, of which it picks the one this processor runs best | MIT (`LICENSE`) |
| `libomp.dll` (Windows only) | LLVM's OpenMP runtime, which llama.cpp's Windows build loads | Apache License 2.0 with LLVM Exceptions (`LICENSE-LLVM-OpenMP`) |
| (compiled into llama.cpp's libraries) | cpp-httplib and nlohmann/json, the server's HTTP and JSON, as llama.cpp b10896 vendors them | MIT (`LICENSE-cpp-httplib`, `LICENSE-jsonhpp`) |
| (compiled into the Windows libraries only) | BoringSSL 0.20260903.0, its TLS; on Linux llama.cpp uses the system's OpenSSL 3 instead | Apache License 2.0 (`LICENSE-BoringSSL`) |
| `models/Qwen3-1.7B-Q8_0.gguf` | Qwen3-1.7B, 8-bit weights | Apache License 2.0 (`models/Qwen3-1.7B-Q8_0-LICENSE`) |

### llama.cpp's server — `llama-server`

The program that runs the model. At the chat's first question JTests starts it on a free port of this computer only
(`127.0.0.1`), its reasoning ("thinking") off, and asks it as an OpenAI-compatible server; it stops it with itself, or
when another model is chosen.

- **What is carried**: of llama.cpp's build b10896 for the platform, as its project publishes it, the server and the
  libraries it loads — not the other tools of the build, which JTests does not use. On Linux, the libraries keep
  their symbolic links (`libllama.so.0` → `libllama.so.0.4.0`), which the import makes again.
- **Licence**: the MIT License (`LICENSE`, "Copyright (c) 2023-2026 The ggml authors").
- **Source**: https://github.com/ggml-org/llama.cpp, the release and tag `b10896`.

### Qwen3-1.7B — `models/Qwen3-1.7B-Q8_0.gguf`

The model's weights: Qwen3-1.7B, published by the Qwen team, 8-bit, in llama.cpp's GGUF format, as Qwen publishes it.

- **File**: `Qwen3-1.7B-Q8_0.gguf`, carried unmodified, SHA-256
  `061b54daade076b5d3362dac252678d17da8c68f07560be70818cace6590cb1a` — the build checks it, the manifest gives it,
  the import checks it again.
- **Licence**: the Apache License 2.0 (`models/Qwen3-1.7B-Q8_0-LICENSE`, the licence file of the model's repository).
- **Source**: https://huggingface.co/Qwen/Qwen3-1.7B-GGUF.

A GGUF model the user imports of their own goes into `models/` too, with no licence beside it: JTests does not vet it,
and says to use only a model whose licence allows the use. A 1.2.0 with-model distribution carries the same llama.cpp
and model in `llm/` beside its jar (`llm/model.gguf`, `llm/model-LICENSE`), and runs it there.

## What a demo's movie may download — FFmpeg

**What it is for.** A demo's movie is written as MP4 or WebM by an FFmpeg, run as a program of its own and passed the
frames; JTests writes a GIF itself. The distributions carry no FFmpeg. On the user's request (*Movie… ▸ Download
FFmpeg*), JTests downloads one build, pinned (`FfmpegRelease`): FFmpeg 9.1, the LGPL variant of BtbN's FFmpeg-Builds
(https://github.com/BtbN/FFmpeg-Builds, linked from ffmpeg.org's download page), release
`autobuild-2026-11-30-12-45` — a month's last build, which BtbN keeps two years. It takes the archive only when its
SHA-256 is the one JTests was tried with, and keeps of it, unmodified, in `~/.jtests/ffmpeg/<archive's name>/`:

| File | What | Licence (its text) |
|---|---|---|
| `ffmpeg` (`ffmpeg.exe`) | FFmpeg's command-line program, static: it writes MP4 (MPEG-4 Part 2 video, no H.264) and WebM (VP9) | GNU LGPL version 3 (`LICENSE.txt`, the archive's) |
| `LICENSE.txt` | the build's licence | — |

The archive is a `.tar.xz` on Linux, read with XZ for Java (0BSD, in `jtests.jar`), and a `.zip` on Windows.

## What a distribution does not carry: a browser

Playwright installs its own Chromium for the project's tests, but that build is Google's **Chrome for Testing**:
"Copyright Google LLC. All rights reserved", under Google's terms, and its Widevine component says it may not be
distributed without a licence from Google. A distribution therefore drives the **Google Chrome or Microsoft Edge
installed on the computer** — Chrome if both are, or the one `--browser chrome|msedge` names. JTests installs nothing
in it: no extension, no profile of yours (Playwright starts it with a profile of its own).

## What a ready-to-run suite carries

A **ready-to-run suite** (*File ▸ Export tests…*, or *Export…* in Tests, a test or a suite, as *Ready-to-run suite
(this computer's platform)*) is a site's tests and suites, compiled, with what runs them
on a computer where nothing is installed but Chrome or Edge: `run-tests.sh` (or `run-tests.bat`) starts JTests'
`ConsoleRunner` on the runtime it carries, which runs the tests on the JUnit Platform and drives the browser through
Playwright. It redistributes the same components as a distribution, taken from the JTests that exports it — so it
exists for that JTests' platform only, Linux x64 (`.tar.gz`, its executables 0755) or Windows x64 (`.zip`):

| Path | What | From a distribution | From a source build |
|---|---|---|---|
| `jtests.jar` | JTests (its runner, `ConsoleRunner`), Playwright for Java, JUnit, the libraries `NOTICE` lists | `jtests.jar` | `app/target/jtests.jar` |
| `jre/` | the Java runtime, with its `legal/` (followed where the JDK links its licence files) | `jre/` | the JDK it runs on, `external/jdk`, without `lib/src.zip` and `jmods/` — larger |
| `node/node` (`node/node.exe` on Windows), `node/LICENSE` | Node.js, for Playwright's driver, and its licence | `node/` | `external/node/bin/node`, `external/node/LICENSE` |
| `licences/` | the licence texts of the libraries in `jtests.jar`, `Apache-2.0.txt`, `README.md` | `licences/` | `app/target/dist/licences` (the build collects them), `app/src/licences`, `LICENSE` |
| `LICENSE`, `NOTICE` | JTests' licence and notice | beside the jar | the project's |
| `tests/` | the user's tests and suites: `classes/`, `java/`, `run.properties` | — | — |
| `README.md`, `run-tests.sh` / `.bat` | how to run it; the launcher | written by JTests | written by JTests |

Each component keeps the licence it has in a distribution, its text beside it, unmodified; `NOTICE` needs no new
entry, for nothing else is carried. **No browser**: as a distribution, it drives the Chrome or Edge installed (or the
one `JTESTS_BROWSER_CHANNEL` names; on Linux, with `JTESTS_BROWSER_CHANNEL` set empty and `PLAYWRIGHT_BROWSERS_PATH`
given, a Chromium of the user's own). JTests refuses
to write one when a component or its licence text is missing (`RunnableSuite.check`, `ProgramFiles`) rather than
ship it without, and from a JTests run from its classes, which has no jar to carry.

## Building a distribution

`scripts/linux/setup.sh` downloads each platform's Node.js into `external/dist/`, and with `--model` llama.cpp for
each platform, the model (checked against its SHA-256) and the two licences — the URLs and versions are those
`externals.conf` names. `scripts/linux/package.sh` then makes the archives in `releases/`, and with `--with-model` the
two model packs (`app/pom.xml`, profiles `dist` and `dist-model`; `app/src/assembly/`: `base-*`, `linux.xml`,
`windows.xml`, `model-pack-*.xml`). A pack's manifest is written by `ModelPackBuild`, the class whose reader the import
uses, from the files the profile gathered; it refuses weights whose SHA-256 is not `MODEL_SHA256`.

The product names here are trademarks of their respective owners; JTests is not affiliated with any of them
([NOTICE](../NOTICE)).
