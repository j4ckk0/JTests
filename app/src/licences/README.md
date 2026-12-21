# The licences of what JTests carries

Every distribution holds, in this folder, the licence and notice texts of the third-party software it carries
(NOTICE, beside it, lists them all with their sources) — and so does every ready-to-run suite exported from JTests,
which carries the same:

- `Apache-2.0.txt`: the Apache License 2.0, JTests' own licence and that of most libraries in `jtests.jar` —
  gson, Kotlin, Okio, OpenTelemetry, JSpecify, Playwright for Java… —, which carry no copy of their own.
- `<library>/`: the licence and notice files a library of `jtests.jar` carries itself, as it carries them: Jackson,
  JUnit (the Eclipse Public License 2.0, `LICENSE.md`), Playwright's driver (and its `ThirdPartyNotices.txt`), the
  Anthropic SDK, SLF4J, OkHttp's public suffix list, Apache PDFBox (`pdfbox/`, `fontbox/`, `pdfbox-io/`: its LICENSE
  also holds the terms of what it carries — Adobe's glyph lists, font metrics and CMaps, the Liberation Sans font
  under the SIL Open Font License, TwelveMonkeys, Unicode data), Commons Logging…
- `jtests-frontend/static/licences/3rdpartylicenses.txt`: the page's libraries — Angular, RxJS, tslib.
- `standardwebhooks/LICENSE`: Standard Webhooks' MIT licence, which its jar does not carry — taken from its source,
  https://github.com/standard-webhooks/standard-webhooks/blob/main/libraries/java/LICENSE.
- `xz/COPYING`: XZ for Java's BSD Zero Clause licence, which its jar does not carry — taken from its source at
  1.12, https://github.com/tukaani-project/xz-java/blob/v1.12/COPYING.

Beside them: `jre/legal/` (the Java runtime's) and `node/LICENSE` (Node.js and what it embeds). A distribution carries
no language model: a model pack, downloaded apart and imported into JTests' data folder (`~/.jtests/llm`), carries its
own licences beside what it holds — `LICENSE` (llama.cpp), `LICENSE-cpp-httplib` and `LICENSE-jsonhpp` (what
llama.cpp compiles in), on Windows `LICENSE-BoringSSL` (the same) and `LICENSE-LLVM-OpenMP` (`libomp.dll`), and
`models/Qwen3-1.7B-Q8_0-LICENSE` (Qwen3-1.7B). doc/COMPONENTS.md in the source says what each is for.
