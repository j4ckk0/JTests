# Changelog

What each version brought, newest first: `scripts/linux/release.sh` publishes a version with its "## <version>"
section as the notes.

## 0.1.0

- A guided browser (Playwright for Java, the project's Chromium or this computer's Chrome or Edge) that opens a web
  application and logs in by its login form, or lets the user log in by hand.
- A guide, one step at a time: the page read as its ARIA snapshot, a language model asked for the next step from a
  closed set, the step checked, highlighted with its caption, performed once the user agrees; a replay.
- A workbench: sites, each with its login for the session (in memory only); the chat's guide saved as a JUnit 5
  test for Playwright for Java, compiled when saved, with checks (expect_visible, expect_text); the tests listed
  with their last result, their Java shown; suites (JUnit Platform suites) made of them; runs in a JVM of their own,
  followed live, stopped, kept with their results.
- A page of views: Chat, Tests, Suites, Runs, Sites, Language model, under a bar with the site, its login, the model.
- The page's DOM read, frames included, and the page analysed by the model from a screenshot or from its DOM.
- The language models: Ollama or any OpenAI-compatible server, or Claude (Anthropic's Java SDK).
