# JTests

**Describe a test in plain words. JTests writes it, runs it, and plays it back as a guided demo.**

You tell it what to do — *“log in”*, *“add the backpack to the cart”*, *“check the cart shows 1 item”* — and JTests,
with a language model, finds each element on the live page, does the step in a browser and checks it. What you get is
an ordinary **JUnit 5 + Playwright** test, yours to keep, edit and run anywhere — for any web site, without its source
code and with nothing installed on it.

Free and open source (Apache 2.0) · Linux and Windows · runs on your computer, with a model on your computer or
Claude online · English and French.

**[⬇ Download the latest release](https://github.com/j4ckk0/JTests/releases/latest)** — unpack, start, and your
browser opens it ([Quick start](#quick-start)).

<!-- A row wider than the page, GitHub scrolls it sideways: nowrap keeps each cell as wide as its longest legend line,
     and the picture fills the cell. Each picture opens at full size. -->
<table><tr>
<td nowrap valign="top"><a href="doc/images/build.png"><img src="doc/images/build.png" width="780" alt="Build: the site, the test, the chat that built it, and its steps, each passed"></a><br><b>1. Say what to test</b><br>In Build, you type what to do, one request at a time. The chat finds the element<br>on the live page, does the step out of sight and checks it. On the right, the test<br>as it grows: each step with its browser action and its check.</td>
<td nowrap valign="top"><a href="doc/images/test.png"><img src="doc/images/test.png" width="780" alt="A test and its plan: each step, what it does and what it checks, editable"></a><br><b>2. Keep it, edit it</b><br>Tests lists what you built. Each test keeps your words and a plan: its steps and<br>their checks, editable in place. Run it here, open it again in Build, or export it<br>as an ordinary JUnit 5 + Playwright project.</td>
<td nowrap valign="top"><a href="doc/images/run.png"><img src="doc/images/run.png" width="780" alt="A failed run: the step that failed, what it waited for, and the page at that moment"></a><br><b>3. See why a run failed</b><br>Runs keeps every run. Here step 6 failed: the test waited for “Transfer #59 is on<br>its way.”, and the page said Transfer 63. Below, the page as it was at that moment,<br>and the trace to replay it.</td>
<td nowrap valign="top"><a href="doc/images/monkey-test.png"><img src="doc/images/monkey-test.png" width="780" alt="The monkey test: each other value tried, and how the site took it"></a><br><b>4. Let the monkey test try</b><br>The monkey test plays your test again with other values: empty, too long, the limits<br>and just past them, other choices. Each variant says whether the site took it as the<br>test did, or how it refused it. Keep the ones worth a test.</td>
<td nowrap valign="top"><a href="doc/images/suites.png"><img src="doc/images/suites.png" width="780" alt="A suite: its tests, in order, run together"></a><br><b>5. Group tests in suites</b><br>A suite runs several tests in the order you choose, in the page or from the terminal,<br>and exports as a ready-to-run project.</td>
<td nowrap valign="top"><a href="doc/images/documents.png"><img src="doc/images/documents.png" width="780" alt="Documents: tests proposed from a document, then built"></a><br><b>6. Start from a document</b><br>Add a spec, user stories or a manual: text, Markdown, HTML, PDF, Word or Writer. The<br>model reads it with the site’s map and proposes tests: tick the ones you want, and<br>Build builds them.</td>
</tr></table>

<sub>Scroll sideways for more; click a picture to see it at full size.</sub>

## From a sentence to a test

You say, in Build's chat:

```text
add the backpack to the cart
check the cart shows 1 item
```

JTests finds the button and the cart on the page, does the step out of sight, checks it, and writes:

```java
@Test
@Order(2)
@DisplayName("2. Add the backpack to the cart")
void step02() {
    step(2, () -> {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add the backpack to the cart").setExact(true)).first().click();
        // expected: The cart shows 1 item
        assertThat(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Cart").setExact(true)).first()).containsText("1");
    });
}
```

One test per step, run in order; the login read from the environment, never written in the code. Change it by
talking — *“remove steps 5 to 8”*, *“move step 4 before step 2”*, *« supprime l’étape 3 »* — or export
it as a Maven or Gradle project, a Playwright Test project in TypeScript, or a suite that runs on its own in a CI job.

## What it does

1. **It learns the site.** *Analyse the site* follows its links out of sight — logged in with the login you give for
   the session, opening its menus and tabs — and maps its pages and their forms; the language model says what each
   page is for. The pages your tests reach behind a button, a checkout's, are added as you build. No source code, no
   access to its server.
2. **It builds a test with you, in a chat.** Say what to do, a step per line: *“log in”*, *“add the backpack to the
   cart”*, *“check the cart shows 1 item”*. For each line, the model finds the element on the live page; JTests does
   the step in a browser out of sight and checks its expected result there. Change steps in the chat (*remove steps
   5 to 8*, *move step 4 before step 2*) or with their buttons.
3. **It shows it, and runs it.** **Demo** plays the test in a browser window, each step pointed at and explained: a
   living user guide, which *Demos* films as a GIF, MP4 or WebM movie. **Test** runs it as a CI job would, one result
   per step; a step that fails leaves a screenshot, its trace for Playwright's Trace Viewer, what the browser told and
   a bug report (Markdown). Tests are grouped into suites.
4. **It tries what the test does not.** The **monkey test** plays variants of a test out of sight: in each field it types in,
   the values at its limits and past them; a link's page opened by its address, a form sent with Enter; random clicks
   on the site's links and buttons until a page breaks. Each says how the site took it, and the one worth keeping
   becomes a test.
5. **It proposes tests from a document.** Give it the site's user manual or a specification (Word, LibreOffice
   Writer, PDF, text, Markdown, HTML): the model reads it part by part, with the site's map, and proposes the tests a
   tester would make of it, naming the site's pages, buttons and fields as the site does. Tick those worth building
   in *Documents*: Build makes them one after the other, and each goes in the document's suite.
6. **It exports it**:
   - as a **JTests file**, for another JTests — another computer, another environment;
   - as a **Maven or Gradle project**, to open in IntelliJ IDEA or Eclipse, or run in your build;
   - as a **Playwright Test project in TypeScript**, to run with `npx playwright test`;
   - as a **ready-to-run suite** that needs nothing but Chrome or Edge, and exits 0 or 1 for a CI job.

   A test JTests wrote runs against another environment of the same site — staging, test, production — with
   `JTESTS_SITE_URL`.

## Is it for you?

It helps when you:

- need end-to-end tests of a web application whose code you don't have, or don't want to touch: a vendor's product,
  an intranet, a site under acceptance;
- want tests written by the people who know the application, not by Playwright experts;
- want to show someone how to do a task in an application — the very steps the test checks;
- want the same suite to check every environment.

Know that:

- a small model on your processor guides simple flows and misses elements at times; online, Claude does much better,
  and what JTests reads of the site then goes to Anthropic ([language models](doc/MODELS.md));
- a login JTests cannot fill (single sign-on, a second factor, a captcha) is done by hand, in a browser window;
- a test that changes data changes it wherever it runs, production included, and so does its monkey test, whose variants send
  forms with other values: JTests asks once for each site before they do;
- you should test only sites you are entitled to automate.

## Quick start

1. Download the archive for your platform — Linux x64 or Windows x64 — from the
   [Releases page](https://github.com/j4ckk0/JTests/releases), and unpack it. It carries its own Java runtime; it
   needs **Google Chrome or Microsoft Edge** installed.
2. Start `./jtests.sh` (Linux) or `JTests.exe` (Windows): your browser opens JTests at `http://127.0.0.1:8096/`.
3. **Give JTests a language model.** JTests comes without one. The simplest, free, and with nothing leaving your
   computer: Ollama, running Qwen3-1.7B.
   1. Install Ollama: https://ollama.com/download (Linux, Windows, macOS). Once installed, it runs in the
      background.
   2. In a terminal (on Windows, PowerShell), type `ollama pull qwen3:1.7b`. It downloads the model, 1.4 GB, once.
   3. In JTests, open *Language model* and choose *Ollama, on this computer*. Its address is filled in, and the models
      it has are listed beneath: click `qwen3:1.7b`, then **Use this model**.

   Without Ollama, JTests runs the same model with llama.cpp: *File ▸ Download a model…* fetches both from their
   authors. Or download them yourself and import them, in this order (*File ▸ Import a model…*): llama.cpp's archive
   for your platform from its [release b10896](https://github.com/ggml-org/llama.cpp/releases/tag/b10896) (MIT),
   then the model,
   [Qwen3-1.7B-Q8_0.gguf](https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/90862c4b9d2787eaed51d12237eafdfe7c5f6077/Qwen3-1.7B-Q8_0.gguf)
   (1.83 GB, Apache 2.0, from [Qwen's page](https://huggingface.co/Qwen/Qwen3-1.7B-GGUF)).

   Without a graphics card, the model takes from a few seconds to a minute or two for each step. Online, Claude guides
   much better and faster: choose *Claude (Anthropic)* and give an API key of your Anthropic account
   (https://console.anthropic.com/settings/keys); what JTests reads of the site then goes to Anthropic. Which model
   suits your computer: [language models](doc/MODELS.md).
4. *Sites ▸ + New site*, and give its login for the session. In **Build**: *Analyse the site*, create a test, and
   say what it should do. [The user manual](doc/USER-MANUAL.md) goes on from there, task by task.

No site to try it on? [Practice sites](doc/PRACTICE-SITES.md).

## Your data

- A site's login stays in JTests' memory: never on disk, in a log, a model's prompt or a test.
- The model is sent what you ask and what the page shows — never a password. With a model on your computer, nothing
  leaves it.
- A document you propose tests from is sent to the model part by part, the site's login taken out of it, and never
  kept. To a model not on this computer, only once you let documents go to it.
- Your tests, the sites' maps, the runs and the tests proposed are files in `~/.jtests/workspace`, yours to read,
  version and edit.

All of it, in detail: [the user guide](doc/USER-GUIDE.md#your-data).

## Learn more

| | |
|---|---|
| [User manual](doc/USER-MANUAL.md) | what to do, task by task: install, a model, a site, a first test, demos and movies, runs, suites, tests from a document, variants, export, troubleshooting |
| [User guide](doc/USER-GUIDE.md) | the modes, the chat's commands, each view, the workspace, export and import, command-line options, how it works |
| [Language models](doc/MODELS.md) | which model suits your computer, where to get it, how to import one |
| [Practice sites](doc/PRACTICE-SITES.md) | sites made for practising test automation, and the small shop a clone serves |
| [Building from source](doc/BUILDING.md) | the build, the packages, the project's layout |
| [Architecture](doc/ARCHITECTURE.md) | the modules, the API, where a feature goes |
| [What JTests carries](doc/COMPONENTS.md) | each component of a distribution, what it is for, its licence |
| [Changelog](CHANGELOG.md) | what each version brought |

## Third-party software and trademarks

[NOTICE](NOTICE) lists every third-party component JTests carries, with its source and licence; each distribution
holds their licence texts in `licences/`, `jre/legal/` and `node/LICENSE`.

- **In `jtests.jar`**: JToolsFramework, Playwright for Java, Anthropic's Java SDK and their dependencies (Apache
  License 2.0 or MIT) — Playwright's driver jar carries its Trace Viewer, which JTests serves unmodified, on this
  computer, to show a failed test's trace; XZ for Java (0BSD), which reads the FFmpeg archive JTests downloads; Apache PDFBox (Apache License 2.0, with the
  Liberation Sans font under the SIL Open Font License and Adobe's font data under their terms) and Commons Logging
  (Apache License 2.0), which read a PDF a suite is made from; the page's Angular (MIT), RxJS (Apache License 2.0) and tslib (0BSD); JUnit 5, to compile and
  run the saved tests (Eclipse Public License 2.0, carried unmodified, its source at
  https://github.com/junit-team/junit5).
- **Beside it**: a Java runtime (Eclipse Temurin, GPL v2 with the "Classpath" exception) and Node.js (MIT).
- **In a ready-to-run suite** you export: the same jar, runtime and Node.js, with the same licence texts.
- **Named by a project you export, not carried**: a Maven or Gradle project names JUnit 5 and Playwright for Java;
  a Playwright Test project names Playwright Test (`@playwright/test`, Apache License 2.0) and the types of
  Node.js (`@types/node`, MIT). Maven, Gradle or npm downloads them; the project's README lists them.
- **Run if you installed it, or downloaded when you ask; not carried**: FFmpeg, to write a demo's movie as MP4 or
  WebM. JTests runs an `ffmpeg` as a program of its own and passes it the frames: the one you chose, else the one it
  downloaded, else the one on your `PATH`. The formats it writes, their codecs, licences and patents are those of
  that build. On your request (*Demos ▸ Download FFmpeg*), JTests downloads one pinned build from BtbN's
  FFmpeg-Builds on GitHub (FFmpeg 9.1, LGPL v3; its build scripts MIT), checks its SHA-256, and keeps its `ffmpeg`
  and its licence in `~/.jtests/ffmpeg/`; that build has no H.264 encoder, so its MP4 plays in players such as VLC,
  not in web browsers. Without FFmpeg, a movie is an animated GIF, which JTests writes itself with the Java runtime's own
  image classes.
- **No model is published with JTests**: neither llama.cpp nor Qwen3-1.7B, nor the model packs that carried them.
  Ollama runs the same model; or JTests downloads llama.cpp and the model from their authors when you ask it
  (*File ▸ Download a model…*), or you download them yourself and import them ([language models](doc/MODELS.md)). For that archive, `jtests.jar` carries the licence texts it lacks:
  llama.cpp's, cpp-httplib's and nlohmann/json's (MIT), BoringSSL's (Apache License 2.0), written beside the server.

This is not legal advice: for a commercial distribution, have a lawyer read the terms. Playwright, Claude, Google
Chrome, Microsoft Edge, FFmpeg, VLC, Ollama, Qwen, llama.cpp, GitHub, Hugging Face, Node.js, npm, TypeScript, IntelliJ IDEA, Eclipse, Maven, Gradle, Microsoft Word,
LibreOffice, Apache PDFBox, Adobe and the other product names here
are trademarks of their respective owners. JTests is not affiliated with, nor endorsed by, any of them.

## Licence

Apache License 2.0 — see [LICENSE](LICENSE). Copyright 2026 jtools.org. The tests JTests writes for you are yours,
under the terms you choose.
