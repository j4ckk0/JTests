# JTests — building from source

How the project is built, packaged and laid out. [ARCHITECTURE.md](ARCHITECTURE.md) says where a feature goes.

## Building from source

JTests is built on [JToolsFramework](https://github.com/j4ckk0/JToolsFramework) 1.8.0, from Maven Central. Everything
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

## The trial of the chat's reading

How well the chat reads a change of the steps — "remove the payment step", "swap the arrival and the nights steps"
— is measured on real models, served by Ollama, by a test that runs only when asked (`model/…/EditTrialTest`): each
sentence of six tests is read as Build reads it, by the chat's own patterns, else by the model, and scored
against what a person means. It changes nothing and fails on no score; each sentence's reading goes to
`model/target/edit-trial/`.

```bash
mvn -o -pl model -am test -Dtest=EditTrialTest -Dsurefire.failIfNoSpecifiedTests=false \
    -Djtests.trial.model=qwen3:1.7b,qwen2.5:7b      # the models Ollama serves; -Djtests.trial.sets=shop,library,booking,mail,support,bank,
                                                    # -Djtests.trial.runs=2, -Djtests.trial.system=FILE: a prompt to try,
                                                    # -Djtests.trial.numbered=false: the steps' words not read first
```

The six tests (`EditTrialSets`): a shop, the sentences the prompt was tuned on; a library and a booking site, both
with a login, written to measure, then each the source of some of the chat's patterns; a webmail, written on 13
December 2026 and held out until the steps' words were read; a support desk, written after, held out until a step a
place names, a check no longer wanted and a sentence numbered in part were read — a new set, written before any
change made from it, is what measures fairly; a bank transfer, written the same day after all those changes, held
out: nothing is changed from it — its readings were written before its first run, and one only corrected after it,
"supprime la dernière étape" read as removing the last step being right too. The scores of that day, two runs each:
the readings right of the sentences the chat's own patterns do not read, by the steps' words
(`StepNumbering.numbered`, every one right: 13, 8, 8, 8, 11 and 10 sentences) or by the model; before steps named
together were read, in brackets:

| Model | shop | library | booking | mail | support | bank (held out) |
|---|---|---|---|---|---|---|
| qwen3:1.7b (MODELS.md's choice without a graphics card) | 23, 23 of 23 (21, 21) | 15, 14 of 17 (14, 14) | 14, 14 of 16 (15, 15) | 14, 14 of 17 (14, 14) | 19, 19 of 21 (19, 19) | 16, 16 of 20 |
| qwen2.5:7b | 20, 20 of 23 (18, 17) | 16, 16 of 17 (16, 16) | 15, 15 of 16 (15, 15) | 13, 14 of 17 (14, 13) | 20, 21 of 21 (21, 21) | 16, 16 of 20 |

What the bank showed was left, but for one, mended since — so the bank is no longer fully held out: a score of it
from now on includes one sentence mended for it. "Remove the template and reference steps", taken for steps to add,
is now a change of the steps, which the steps' words number (*remove steps 8 and 9*); measured again the same day,
two runs each, the bank's readings right are 16, 17 of 21 for the 1.7b and 17, 17 of 21 for the 7b, 11 of them by the
steps' words, and the chat reads its 3 by itself right. Still left: the French words no
other set has — *le modèle*, the template, *le solde*, the balance — not read as the steps' own; "right after the
amount" and "swap the amount and the reference" read as the step next to it by the 7b.

A small model is sensitive to its input far beyond what two runs show: two words of a step that has nothing to do
with paying — a product's name — move qwen3:1.7b's reading of "the payment step" in five sentences of the shop. A
difference of two or three between two prompts is no evidence; a change is worth making when it holds on each set.

How well Build finds a step — "go back to the home page", "log out", "type Tea as the product" — is measured the same
way (`runner/…/BuildTrialTest`): each case a test of its own on the fixture shop, in a headless Chromium, driven
through the chat as the page drives it. The steps before the case are said one message each and answered by a
script, so that the site's map learns them as it would; the case's sentence is answered by the model, and the action
it adds scored against what a person means. Its lines go to `runner/target/build-trial/`.

```bash
mvn -o -pl runner -am test -Dtest=BuildTrialTest -Dsurefire.failIfNoSpecifiedTests=false \
    -Djtests.trial.model=qwen3:1.7b,qwen2.5:7b      # -Djtests.trial.runs=2, -Djtests.trial.cases=WORD: those cases
                                                    # only (a word of their names, or tuning, held_out, new, fresh)
```

Its cases come in pairs, the same sentence in English and in French: 10 to tune on, 14 held out, measured only, 14
new ones and 16 fresh ones (below).
The scores of 13 December 2026, two runs each, the right actions of each half; before the model was told the test's
first page, in brackets:

| Model | tuning | held out |
|---|---|---|
| qwen3:1.7b | 6, 7 of 10 (5, 4) | 7, 6 of 14 (7, 7) |
| qwen2.5:7b | 8, 8 of 10 (6, 6) | 12, 12 of 14 (12, 11) |

"Go back to the home page" from a page without the site's menu, which the 1.7b and the 7b sent to /orders, now goes
home, four times in four for each; held out, the 7b goes home from the help page too, the 1.7b still does not. What
the 1.7b gets wrong is a click on an element the sentence does not name — the product field to log out —, the 7b's
misses an answer that it cannot. Neither logs out from the orders page, which has no link to it. "Save the order",
held out, shows how far a small model moves with any change of its input: four runs each, the 1.7b was right 1 time
in English and 4 in French before, 4 in English and 0 in French after.

That click on an element the sentence does not name is caught, not refused: a click or a fill whose element has none
of the sentence's words — a CSS selector read by the name the page's elements give it — is kept, and the chat says
*Step 4 acts on css "#product" (textbox "Product"), which has none of your words: if it is not what you meant, say
undo.* Refusing them would have refused right ones too: in the runs above, 9 of the 54 right clicks and fills had none
of the words — `input[name=q]` for "search for tea", the e-mail field, "rapports" for Reports. Measured the same day,
two runs each, the scores as before (1.7b 7, 6 of 10 and 6, 6 of 14; 7b 8, 8 and 11, 12), every click or fill on a
wrong element was doubted, 14 of 14 for the 1.7b and the 7b's one; the wrong steps not doubted were navigations —
/menu, /contact-us — and the right field typed the wrong value, "du thé" (doubted once, through the quotes below). 7
right steps were doubted; three causes were then mended — a selector's quotes, *e-mail* for Email, *rapports* for
Reports —, two of them held-out cases, so what follows is no longer held out: the three pairs run again, two runs
each, 20 of their 24 steps were right and none of them doubted; the 1.7b's click on the Menu for "ouvre les rapports",
wrong, still was. The quotes were not met again — every selector that time had the list's own —: a unit test covers
them.

On 14 December 2026, 14 new cases were written — 7 pairs, the help page's FAQ and opening hours, the contact form's
message and its Send, the home's *Add to favourites*, the settings from the profile, the orders from the help — and
their right actions set before any change was measured on them. Run alone on the code of that day, two runs each:
the 1.7b 7, 9 of 14, the 7b 10, 9. The whole trial then, two runs each:

| Model | tuning | held out | new |
|---|---|---|---|
| qwen3:1.7b | 8, 7 of 10 | 5, 6 of 14 | 10, 10 of 14 |
| qwen2.5:7b | 8, 8 of 10 | 13, 11 of 14 | 10, 10 of 14 |

The 1.7b's wrong steps kept, 12 and 13, were doubted 8 and 10 times, the 7b's 3 and 3, 0 and 2 times; each run, one
right step was doubted, *ajoute cette page à mes favoris* for *Add to favourites*. Neither model sends the message:
both type one instead.

A doubt of a navigation to a page the site's map has not seen — the 1.7b's /contact-us for "contact us" — was tried
in that run, and dropped: in four runs it caught 3 wrong navigations, /contact-us once and #/faq twice, and doubted 15
right ones, /orders, /settings, /profile, /logout, / and #/hours. A map learned from Build's steps keeps only the
links to pages it knows, so almost every page a test goes to first is one it has not seen; and /settings, /reports
and /contact are reached by a script, which no map's links show.
The new cases, which that run showed, are held out for it no longer.

Later that day, 16 fresh cases were written — 8 pairs: the help from the orders, the reports from the home, writing
to the shop from the orders (pages with no link to where the sentence goes), the frequently asked questions, the
settings saved, the profile from the home, signing out from the profile, the contact form sent once filled — and
their right actions set before the changes they measure were made. On the code of that day, two runs each: the 1.7b
7, 7 of 16, the 7b 9, 9. Both type values no one gave: "write to the shop" fills the product with Tea.

Two changes were then made for "send the message", which neither model sent, and measured together in one run of the
whole trial on 15 December 2026, two runs each — so which of the two did what cannot be told. The elements put first
for the model read a word in English and in French alike, *envoie* as *send*, and of those matching as many words put
first the one the request's verb names: the button Send before the field Message. And the prompt says that a fill's
value is never made up, and that a request to send, save or confirm clicks the button that does it.

| Model | tuning | held out | new | fresh |
|---|---|---|---|---|
| qwen3:1.7b | 7, 7 of 10 (8, 7) | 6, 6 of 14 (5, 6) | 11, 13 of 14 (9, 9) | 7, 6 of 16 (7, 7) |
| qwen2.5:7b | 8, 8 of 10 (8, 8) | 12, 12 of 14 (13, 11) | 10, 10 of 14 (10, 10) | 9, 8 of 16 (9, 9) |

In brackets, the runs before; the new cases' FAQ and opening hours are now scored right only for the help page's own
`/help#/faq` and `/help#/hours`, which the 1.7b's earlier "navigate #/hours", scored right twice, is not: the model's
`#/hours` is read against the site's root and shows the home. The gain is the case the changes were made for: the
1.7b sends the message 4 times in 4, from none; the 7b still types one of its own. Nothing else moved beyond what two
runs of the same code differ by, and the fresh cases, written before, show no gain: "submit the form" now clicks Send,
"envoie le formulaire", which the 1.7b sent twice before, now clicks the Message field. The steps no model could give
rose, the 1.7b's from 5, 3 to 7, 5 and the 7b's from 7, 9 to 8, 10. The 1.7b's wrong clicks and fills kept, 14 and 16
(16 and 19 before, doubted 13 and 16 times), were doubted 13 and 15 times; the 7b's, 6 and 6, all of them (4 and 6 of 6 before); right steps
doubted, the 1.7b's 3 and 3 as before, the 7b's 3 and 4 (5 and 5).

In the same run, a navigation that lands on a page not found, or on the same page as another address the test went
to, was said in the chat — *Step 4 goes to /#/hours, which shows the same page as /home: if it is not what you meant,
say undo.* It was said once, for that 1.7b's `#/hours`, wrong, and for none of the 32 right navigations. The other
wrong ones went to real pages, /orders for the reports and /help for the orders, which it does not judge; and no
address was made up that time. What it catches of those is shown in a real browser on the fixture shop
(`runner/…/BuildLandingTest`): /contact-us, /menu and `#/hours` said, /orders, /settings, /reports, /help, / and
/help#/hours not. A site that answers an unknown address with a redirect to its home is not caught: the address
landed on is then the home's own.

## Project layout

```
core/      JTests: Build (build/), the site maps (sitemap/), the workbench (workbench/), a test's plan
           (plan/), the steps (step/), the prompts (prompt/), the test and suite writers (script/), the integrated
           models and their import (integrated/), the ports (port/)
browser/   PlaywrightBrowser: the guided browser, the login form, the highlight, the demo's pointer, the page's
           elements and outline read, the DOM read, Chrome or Edge found
model/     ModelProviders: the integrated model (EmbeddedModel), Ollama or an OpenAI-compatible server, Claude
runner/    JUnitTestExecutor: the tests compiled and run in a JVM of their own (JUnitChildRunner); ConsoleRunner, a
           ready-to-run suite's main
api/       JTestsApi, BuildApi, WorkbenchApi: the HTTP API over core
frontend/  the Angular page: build/, tests/, suites/, runs/, sites/, model/ (src/app/api.service.ts: the API's mirror)
app/       Launcher: the program; ProgramFiles: what a ready-to-run suite carries of it; src/assembly: the
           distributions and the model packs
doc/       USER-MANUAL.md (task by task, for a user), USER-GUIDE.md (each mode and view, the workspace, export
           and import, the options), BUILDING.md (this page), ARCHITECTURE.md (the modules, the API, where a feature goes), COMPONENTS.md (what a distribution and
           a model pack carry), MODELS.md (the models to download, and their import), PRACTICE-SITES.md (sites to try
           JTests on)
```
