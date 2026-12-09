# What a distribution carries, and why

A JTests distribution — `jtests-<version>-<platform>` and its `-with-model` twin — is a folder you unpack and run:
nothing to install. Besides JTests itself, it carries the programs JTests needs to run, each with its licence. This
page says what each one is, what JTests uses it for, where it sits in the folder, its licence and where its source is.
[NOTICE](../NOTICE) lists them too, with the Java libraries inside `jtests.jar`.

| Folder | What | Why JTests needs it | Licence (its text) |
|---|---|---|---|
| `jtests.jar` | JTests and the Java libraries it uses | the program | Apache License 2.0 (`LICENSE`), the libraries' in `NOTICE` |
| `jre/` | a Java 25 runtime (Eclipse Temurin), trimmed to the modules JTests uses | runs `jtests.jar` | GPL v2 with the "Classpath" exception (`jre/legal/`) |
| `node/` | the Node.js executable, 24.21.0 | runs Playwright's driver | MIT, with what Node.js embeds (`node/LICENSE`) |
| `llm/` (with-model only) | llama.cpp's server, b10896 | runs the integrated model on the computer | MIT (`llm/LICENSE`) |
| `llm/model.gguf` (with-model only) | Qwen3-1.7B, 8-bit weights | the integrated language model | Apache License 2.0 (`llm/model-LICENSE`) |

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

## The integrated model — `llm/`, with-model distributions only

**What it is for.** In Build, a language model reads the page and finds each step of a test; it also says what a
site's pages are for, when the site is analysed. A with-model distribution carries one, so that JTests works with nothing else
installed and nothing leaving the computer. When no other model has been chosen, JTests uses it (*Language model ▸
The integrated model*). It is a small model, run on the processor: it guides simple flows, answers in seconds to a
minute, and does not read screenshots — a larger model (Ollama, a server, Claude) guides better.

### llama.cpp's server — `llm/llama-server`

The program that runs the model. At the chat's first question JTests starts it on a free port of this computer only
(`127.0.0.1`), its reasoning ("thinking") off, and asks it as an OpenAI-compatible server; it stops it with itself.

- **What is carried**: llama.cpp's build b10896 for the platform, as its project publishes it — `llama-server`, the
  libraries it loads (`libggml*`, `libllama*`), and the other tools of the build, which JTests does not use.
- **Licence**: the MIT License (`llm/LICENSE`, "Copyright (c) 2023-2026 The ggml authors").
- **Source**: https://github.com/ggml-org/llama.cpp, the release and tag `b10896`.

### Qwen3-1.7B — `llm/model.gguf`

The model's weights: Qwen3-1.7B, published by the Qwen team, 8-bit, in llama.cpp's GGUF format, as Qwen
publishes it.

- **File**: `Qwen3-1.7B-Q8_0.gguf`, carried unmodified, SHA-256
  `061b54daade076b5d3362dac252678d17da8c68f07560be70818cace6590cb1a` — `sha256sum llm/model.gguf` checks it.
- **Licence**: the Apache License 2.0 (`llm/model-LICENSE`, the licence file of the model's repository).
- **Source**: https://huggingface.co/Qwen/Qwen3-1.7B-GGUF.

## What a distribution does not carry: a browser

Playwright installs its own Chromium for the project's tests, but that build is Google's **Chrome for Testing**:
"Copyright Google LLC. All rights reserved", under Google's terms, and its Widevine component says it may not be
distributed without a licence from Google. A distribution therefore drives the **Google Chrome or Microsoft Edge
installed on the computer** — Chrome if both are, or the one `--browser chrome|msedge` names. JTests installs nothing
in it: no extension, no profile of yours (Playwright starts it with a profile of its own).

## Building a distribution

`scripts/linux/setup.sh` downloads each platform's Node.js into `external/dist/`, and with `--model` llama.cpp for
each platform, the model (checked against its SHA-256) and the two licences — the URLs and versions are those
`externals.conf` names. `scripts/linux/package.sh` (and `--with-model`) then makes the archives in `releases/`
(`app/pom.xml`, profiles `dist` and `dist-model`; `app/src/assembly/`).
