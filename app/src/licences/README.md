# The licences of what JTests carries

Every distribution holds, in this folder, the licence and notice texts of the third-party software it carries
(NOTICE, beside it, lists them all with their sources):

- `Apache-2.0.txt`: the Apache License 2.0, JTests' own licence and that of most libraries in `jtests.jar` —
  gson, Kotlin, Okio, OpenTelemetry, JSpecify, Playwright for Java… —, which carry no copy of their own.
- `<library>/`: the licence and notice files a library of `jtests.jar` carries itself, as it carries them: Jackson,
  JUnit (the Eclipse Public License 2.0, `LICENSE.md`), Playwright's driver (and its `ThirdPartyNotices.txt`), the
  Anthropic SDK, SLF4J, OkHttp's public suffix list…
- `jtests-frontend/static/licences/3rdpartylicenses.txt`: the page's libraries — Angular, RxJS, tslib.
- `standardwebhooks/LICENSE`: Standard Webhooks' MIT licence, which its jar does not carry — taken from its source,
  https://github.com/standard-webhooks/standard-webhooks/blob/main/libraries/java/LICENSE.

Beside them: `jre/legal/` (the Java runtime's), `node/LICENSE` (Node.js and what it embeds) and, in the with-model
distributions, `llm/LICENSE` (llama.cpp), `llm/LICENSE-LLVM-OpenMP` (Windows: `libomp.dll`) and `llm/model-LICENSE`
(Qwen3-1.7B). doc/COMPONENTS.md in the source says what each is for.
