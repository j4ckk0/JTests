# Changelog

What each version brought, newest first: `scripts/linux/release.sh` publishes a version with its "## <version>"
section as the notes.

## 1.1.0

Three modes: **Build** a test as a plan, each step with its expected result; show it in **Demo**, one step at a time;
run it in **Test**, one result per step, with a screenshot and a bug report when a step fails. Built for Linux (x64)
and Windows (x64), with and without the integrated model: there is no macOS distribution any more.

- Three modes. **Build**: the chat builds a plan, step by step, each step tried live and given its expected
  result, proposed by the model and checked on the page; the plan is kept with its test and edited on the test's
  page. **Demo**: a saved test shown in the browser, one step per Next, its expected results checked. **Test**: a
  test runs as one JUnit test per step, a failure leaving a screenshot; each run has a Markdown bug report.
- A model's `expect_text` without the text expected reads as `expect_visible`: what small models mean by it.
- Fixed: a saved test's login counted as done before a login form drawn by the page's scripts was there, a refused
  login's included; the test now waits for the form to stay gone, as the guide's login does.
- The login is the test's step 1, in the chat, the browser's highlights and the test file; when it was missing, the
  chat says so: "Missing step: the login. Added as step 1", and the request's steps follow from step 2.
- The chat keeps what you typed and read in it (the message, the questions about the page and their answers,
  the test's name, the DOM) while you visit the other views.
- A site opened before its login was given: when the chat's page asks for a login, JTests logs in with the
  login given since, and the login becomes the test's first steps; without one, it says to give it.
- *New chat* clears the conversation for a new test, the browser kept open and logged in.
- The language model's page lists the models the provider serves (Ollama's and an OpenAI-compatible server's
  `/v1/models`, Claude's Models API), to choose with a click, and says when the model saved is not among them.
- The chat in two columns: the conversation as tall as the window, its message box larger; beside it the session
  (site, login, browser, model, and the buttons to open or close the site), how it works, the test to save, its code
  and the page's DOM.
- Fixed: a browser's password manager could fill a site's login, given in JTests, into the language model's form, the
  username as the model and the password as its API key, which the model then received. The model's form is no
  longer filled in, the site logins are no longer offered to the password manager, and JTests refuses a site's login
  as a model or a key.
- `scripts/linux/fixture.local.sh` (and `scripts\windows\fixture.local.bat`): the tests' small shop, served on its own
  to try JTests on (doc/PRACTICE-SITES.md).
- The code's structure, from an architecture review: the chat split into its connection and its guide, the workbench
  into the sites, the test library and the runs; the workspace's records typed (its files keep 1.0.0's format, which
  a test checks); one rule for a site's address; the tests' environment in one place; clearer names
  (`RunStatus`, `TestOutcome`, `Sites.require`…), the same on the page as in the core.
- The comments checked against the code, and corrected where they promised more than it does (twice).
- The architecture reviewed again: the plan is `TestPlan` (`core.plan`); one rule numbers the steps; the runs' JSON
  in `RunJson`; the chat's Demo and Test panes are components of their own.
- Fixed: a test named after a class its file imports (`Order`, `Path`…) is refused with a clear message; analysing
  a screenshot during a demo keeps its step highlighted.
- The language model's page asks a remote server for its models only when you click: only a server on this
  computer is asked as the page opens.
- A test that stopped a run after a fixed 3 s now waits for the run's test to start.

## 1.0.0

The first release, in two versions for Linux (x64), Windows (x64) and macOS (Apple silicon), each with its Java
runtime and the Node.js Playwright's driver runs on, driving the Google Chrome or Microsoft Edge installed on the
computer:

- `jtests-1.0.0-<platform>`: JTests, its language model chosen in it — Ollama or an OpenAI-compatible server on your
  computer or network, or Claude.
- `jtests-1.0.0-<platform>-with-model`: the same, and an integrated model, Qwen3-1.7B run by llama.cpp on the
  computer — nothing more to install than Chrome or Edge, and nothing leaving the computer. A small model: it guides simple flows, and reads no screenshots.

What JTests does:

- A guided browser (Playwright for Java, driving the Chrome or Edge of this computer — a build from source can
  also use Playwright's Chromium) that opens a web
  application and logs in by its login form, or lets the user log in by hand.
- A guide, one step at a time: the page read as its ARIA snapshot, a language model asked for the next step from a
  closed set, the step checked, highlighted with its caption, performed once the user agrees; a replay.
- A workbench: sites, each with its login for the session (in memory only); the chat's guide saved as a JUnit 5
  test for Playwright for Java, compiled when saved, with checks (expect_visible, expect_text); the tests listed
  with their last result, their Java shown; suites (JUnit Platform suites) made of them; runs in a JVM of their own,
  followed live, stopped, kept with their results.
- A page of views: Chat, Tests, Suites, Runs, Sites, Language model, under a bar with the site, its login, the model.
- The page's DOM read, frames included, and the page analysed by the model from a screenshot or from its DOM.
- The language models: the integrated one (with-model versions), Ollama or any OpenAI-compatible server, or Claude
  (Anthropic's Java SDK). A small model's slips are read for what they mean: a navigate whose URL is written as its
  target, a role written as the target's kind.
