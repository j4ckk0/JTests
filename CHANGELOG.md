# Changelog

What each version brought, newest first: `scripts/linux/release.sh` publishes a version with its "## <version>"
section as the notes.

## 1.8.1

- **Build answers sooner on a page with figures that move** — a clock, a count of checks made every minute: when the model
  is asked again, it is told the page as it was, and its server reads only what is new. A model refused twice for the same
  reason is no longer asked the same question a third time.
- After a step that types, chooses or ticks and brings nothing else to the page, JTests writes the check itself — the
  field holds what was put in it — rather than have the model read the whole page again, which takes minutes on a laptop.
- A browser closed or too slow to answer is said as such, no longer as a selector the model wrote wrong.
- **A choice in a list is the option it names**: "DNS monitor" chooses "DNS", and so does a model that answers to type it
  there. An option the list does not have is refused at once, the model told those it has; until now the browser waited
  for it 15 seconds, and the request stopped.
- **A search types your own words**: "search the monitors for photo" types "photo", no longer the longer name the model
  read on the page ("Photo archive").
- **A count is checked in its table's column**: "check that the team Gardeners has one member" checks the figure in the
  row *Gardeners*, column *Members*; until now it looked for the words "1 member", which such a page writes nowhere.
- **A value you give is the one typed**: "keep the history for 90 days" types 90 in the field it names, when a small model
  made up another figure; an e-mail address too. A small model that leaves the page while your request gives a value is
  first told the fields of the page that have your words.
- A test proposed from the site no longer finds an element by an id the site draws anew at each visit, as Metabase's menus
  have, unless nothing else finds it: such a test passed when it was built and failed when it next ran.

## 1.8.0

- **Tests proposed from the site** (*Sites* ▸ a site ▸ *Proposed tests*): once the site is analysed, JTests lists the
  tests its map suggests — each form filled and sent, each required field left empty, each page opened. Tick those you
  want: JTests does each on the site, out of sight, with no language model, and saves it, in a suite of their own, only
  when what it checks is there after its last step and was not before; else it says why. A test that only opens pages is
  built with the site's writes stopped: a link that acts rather than leads somewhere does nothing. A site that stops
  taking logins is waited for. A page whose heading has changed since the analysis — a date, a greeting — is told by the
  next thing its map holds: another heading, its title, a button. What may change at the next visit — a date, a count, a
  greeting with your name — is checked only when the page shows nothing that lasts. The language model, when you ask it,
  says in a sentence what the site is for; it chooses no test.
- A test proposed from the site that creates something gives it a name of its own at each run: `{{run}}` in a step's value
  is a number drawn when the test starts, in its Java and Playwright forms, a demo and Build alike. What it creates stays
  on the site. An earlier version of JTests types `{{run}}` as it is, and cannot read a test that checks a page's title,
  as some of these do.
- **A site that limits logins no longer fails the tests of a long suite**: when it answers a login with 429, too many
  requests, the saved test waits as long as the site asks — a minute when it does not say, never more than two — and
  logs in again, twice at most; the run's output says so. A login refused without that answer is never sent again. The
  tests JTests wrote are brought up to date when they next run; export a suite again for it to have this, in Java and in
  Playwright Test.
- A demo and the monkey test wait too when a site limits logins, by the same rule, and the page says so; until now the demo
  stopped at the step after the login, and the monkey test said that the test failed, or that a variant said nothing.
- *Analyse the site* waits too when the site limits logins; until now it said that the login did not work, or mapped the
  page that refused it, and replaced the site's map with that. Given up or stopped as it waits, it leaves the map as it was.
- Build waits too, and says so in the chat, when it opens a site that limits logins; until now it opened a window for you to
  log in by hand, or went on without being logged in.
- The tests proposed from a site are built by the same rule: JTests waits as long as the site asks, from the first login on.
  It no longer waits when a login is refused without 429, which could lock the account: the building stops there, says so,
  and keeps the tests built.
- A date replaced throughout a test from the chat — "replace 14/04/2027 with 21/04/2027" — is written the way its field
  takes it, and found there however you write it; until now the date field was left empty, with no error, and the test
  went on. A value the field does not take leaves the test as it was, and says so.
- *Analyse the site* maps the page a login leads to on a site that shows it as the login form's answer, at the form's own
  address, and the pages its links lead to; until now it left them out.
- **Analyse the site finds the pages of sites that load their data with POST or over a live connection (WebSocket)**: until
  now such a site showed it one or two pages. While a page opens, it now sends what it sends on its own, as in your own
  browser; once it has opened, and so for whatever the analysis clicks, nothing but reads leaves, as before. The analysis
  therefore changes nothing on the site *beyond what opening its pages does*: a site that marks a message read when it is
  opened marks it read.
- *Analyse the site* no longer takes a page of settings with a password field for the login page, no longer follows a link
  to another application on the same computer, on another port, and visits three days of a calendar rather than each.
- *Analyse the site* says that its map is partial, and why, when a page its links lead to did not open or lies too deep, when
  some of a page's menus or links could not be tried, or when it saw no page beyond the one after the login; until now it said
  that every page was there, and Build then refused the addresses it had missed. Analyse again a site mapped before.
- **The site's map names the pages the analysis saw a link to and had no time to read**, by the words of their links;
  until now they were left out. Build goes to them, and tells a small model of them. The analysis reads near-copies of a page last — the same
  page with another filter, other notes of one kind —, so that its thirty pages show more of the site, and keeps what a
  page alone leads to when the site's menu is long. A small model, under five billion parameters, is no longer told twice
  what the page open shows. With a larger model, what Build tells of the map stays as it was, which served it better. Analyse again a site mapped before.
- Building a proposed test that sends a form no longer lets a link on the way there act on the site: what it sends is
  stopped, and a link that does something rather than lead to its page is told, as for a test that only opens pages.
- A demo no longer stops now and then at a step that worked, when the page is left just as the step's frame is removed.
- A saved test finds the login's fields and button again on sites that make their ids up in letters alone at each load
  (`#mantine-agatjsrha`): such an id is kept only when nothing else finds them. The button that closes a dialog over the
  login is found by its label or its text before its id. A test already saved with such an id is to be built again.
- The site's map says which menu hides a link (*in the menu “…”*), and finds the menus of more sites. An earlier version
  of JTests leaves those links out of a map it reads.
- **A model's server over https with a certificate of its own**: a server refused for its certificate offers
  **See its certificate…** — whom it is made for, its names, who signed it, its dates, its SHA-256 fingerprint, read
  by a handshake alone, nothing sent —, and **Trust this certificate** accepts that very certificate from that server
  only, even when it names another host (a self-signed one). *Language model* ▸ *Certificates* lists the certificates
  trusted, to delete, and **Import a certificate…** trusts a file's authorities (a company's, a proxy's), Claude
  included. They are kept in `~/.jtests/certificates/`, which an upgrade keeps.
- The model import's **Browse…** opens from the folder of the path typed, else from the downloads folder your desktop
  names (*Téléchargements* on a French Linux), and shows no folder before it is clicked.
- Build's chat reads more changes as changes rather than new steps — “et supprime l’étape 8”, “that’s not what I
  meant”, “the test should start with…”, “il manque une étape entre…”, a value changed “throughout the test” — and asks
  first when the model's reading may not be what was said: a step placed away from the start or the end the sentence
  names (“right after logging in”, “après tout le reste”), or moved to one it never names; several steps read where the
  words point to one; one step's change for a value said to change everywhere. A new name quoted is kept as written,
  never translated, and “instead” no longer ends a changed step.
- When the model reads a change that cannot be done on the test, Build's chat asks it again with the reason, and says why
  when no answer can be done. A step moved or inserted “after step 6” goes there, wherever the model put it; and “take
  the 09:12 train instead of the 08:04” changes the step that clicks the 08:04, a value no step types. The model JTests
  downloads gains most on moves and changed steps; on sentences it was never tuned on, the gain is small.
- The integrated model gives its memory back after 10 minutes without a question — about 3.6 GB with Qwen3-1.7B —, and
  loads again at the next one, which takes some 15 seconds more. What it keeps of past questions is limited to 1 GB,
  where llama.cpp's server would take up to 8.
- Ollama's models and the integrated model answer more steadily: asked the same thing on the same page, they nearly always
  give the same answer, where a sentence could be read one way, then another. They are asked for their likeliest answer
  (temperature 0); they are steadier, not better. Another OpenAI-compatible server keeps its own setting, and Claude
  is asked as before.
- Building on a large page with the integrated model: the page's content and the list of its elements are now cut to fit
  the model together. Before, a page long in both was refused, or not answered within the 3 minutes an answer may take.
- Build finds more of the elements the model names: one a page shows in capitals or beside an icon, where the browser knows
  it by another name, and one of several alike — of fifteen “Add to Basket”, the one of the product the request names. When
  nothing tells them apart, the model is asked again, as before; a check is never helped so, since a text the page does
  not show may be the defect the test is there to find.
- Build asks the model again when its action does not fit the element — an option selected in a link, a text typed in a
  button, a click on a list of choices —, telling it what the element is and what fits it. Before, the browser failed on
  the step and the request stopped there.
- A request that is a check from its first words — “Check that 4 issues are still open” — gives a check more often: the
  model is told to verify what the page shows rather than click it, and to go to another page only when it is there.
- A date or a time is typed the way its field takes it: 14/03/2021 in a date field becomes 2021-03-14, where the field was
  left empty before and the test went on. A date that can be two, 03/04/2021 in an English sentence, is asked again.
- A demo types a date, a time or a month right: letter by letter, 2021-03-14 gave the year 10314.
- Build opens a page whose address holds the user's name, as /alice/orders does: the model, told {{username}} in its place,
  answers it so, and the address was refused as none.
- JTests logs in on a page that opens a dialog over its login form, a welcome or a choice of cookies: it closes the dialog
  first, a step the test repeats. It never accepts anything for you: a dialog that can only be accepted is left open.
- JTests logs in when a dialog opens over the login form at the very moment the login is sent: it closes the dialog and
  sends it again, where the browser waited 15 seconds and gave up.
- A saved test logs in again on sites that make up their fields' ids at each load, or whose login form shows another
  button first, such as the one that shows the password: it could build, then never log in when run. A test built before
  keeps its old login steps: build it again.
- A step that types, chooses or ticks no longer stays without an expected result when the model finds none that holds:
  JTests checks that the field holds the value, the option is chosen or the box is ticked, and the chat says so. Never for
  the login or a password. An earlier version of JTests cannot read a test with such a check.
- Build adds a step where it added none: a box the page hides to draw its own is ticked by its label, as a person does,
  where the browser waited 15 seconds and gave up; a button the model calls a link is found, and the other way round; an
  element the model copies whole from the page's list, with the item it belongs to, is understood.
- Build presses the link or the button that holds the words the model clicks when a menu folded to its icons hides those
  words, where the browser waited 15 seconds for them to show and the request stopped there.
- Build types a value the model gives with a click on a text field — “change the phone number to 6085550000” —, where it
  only clicked the field. Not when the sentence asks for a click.
- *Analyse the site* finds far more of some sites. It no longer waits 3 seconds at each move for a site that keeps a
  request open, tries a menu's entry that leads nowhere once instead of on every page, and reads every page before it
  opens menus and presses buttons. Pages whose address holds your username are mapped, the name written `{{username}}`.
  A page that does not open is left out instead of ending the analysis, and one that asks before it is left is left. A
  small site takes a little longer, since its pages are opened twice.
- *Analyse the site* no longer clicks a language's name (*Français*, *Deutsch*…): on a site that keeps the language for
  the account, it changed it.
- **A larger model on a computer without a graphics card has the time to answer**: JTests waits for an answer according
  to the length of what the model reads, 3 minutes for a short question and up to 7 for a long one; until now a model
  such as qwen2.5:7b was cut at 3 minutes, often seconds before its answer. A very long page is shortened when Ollama
  runs the model on the processor, so that it is read in that time.
- **The analysis finds the pages of a site browsed by buttons**: those of its navigation and of its menus are pressed
  when they are no links, then the other buttons of a page that links to hardly any other, and the map says which button
  leads where. As with links, none named like an action, a deletion or a way out is pressed, and nothing a press sends
  reaches the site.
- **A small model follows a request in French far more often than before**: it is told a short French request in its
  own English, which it is asked for first, in about a second. The request is told in French, as before, when that English
  loses a name, a figure or a text between quotes, or makes an order a check; a value to type is never translated. A
  larger model reads your French as it is.
- **A check you ask for is made on the element that shows it**: a sentence with a tag in it, a text the page writes in two
  elements side by side, a box already ticked. Until now JTests could say that the site does not show it, and keep a check
  that failed at each run. What the page really does not show is still kept as you asked it.
- Build no longer asks "a change, or steps to add?" of a sentence that names something new on the site ("call the new page
  “Shop”") or says what the site should show ("the maintenance should be shown on all the pages"): it adds the step.
- A request in French finds the page a site names in English — "la page de statut de la boulangerie", the page *Bakery
  status* — with a larger model on your computer too: what matches the request is looked for by its English as well. The
  model still reads your French. Claude and other servers are not asked for it.
- **Build fills the field you name**: when the model fills another one, whose name has none of your words, JTests tells it
  which field you named, once, and asks again. "Nom d'utilisateur" is the field *Username*, never the field *Name*. A value
  you give for a field you name is typed in the capitals you wrote it in.
- **Build no longer adds a step that leads to the page already open** when you mean something else on it, a tab for
  instance: JTests says so to the model, once, and asks again.
- **Build looks again, once, at a step that has none of your words**: JTests tells the model which elements of the page
  have some, and which list has the option you name ("make it a DNS check"). A value you give is typed where the model
  only clicked the field, and a field without a name is found by the text it shows while empty. The
  first step is kept when the model answers nothing better.
- **Build goes to an address you write**, though the analysis of the site did not find that page.
- **An Ollama model JTests loaded leaves the memory** when you choose another model, when the
  certificates JTests trusts change, and when JTests closes. One that was
  in memory before JTests asked it is left there, and so is a model on another computer.
- **The tests proposed from a site's map** let a page send what it sends on its own as it is opened by its address, as the
  analysis does: a site that asks for its data that way is no longer empty then. What a click sends is still stopped.

## 1.7.0

- **The monkey test** (*Tests* ▸ a test ▸ *Monkey test*): the test played again out of sight with the values worth
  trying in each of its fields, read from what each field accepts — empty, too short or too long, its bounds and just
  past them, a wrong format, a list's other choices; never the login, a password or a card's number —, each stopped
  where the site takes it otherwise than the test, with what the site showed there and the checks that held, verified
  first; whatever the site did, the errors behind it (a script's, a request refused) that the test has not. It also
  goes other ways to the test's steps, which the site should take as the test: a link's page opened by its address, a
  form sent with Enter. And it clicks at random on the site's links and buttons, none named like Log out or Delete nor
  showing the site's login, until a page breaks. A variant is kept as a test of its own, in the suite of the test's variants. The variants send the site's
  forms: JTests asks once for each site.
- **Tests from a document** (*Documents*, in the menu, a list of the documents read beside the one opened, as Suites
  is; *+ Add a document* reads another): a user manual or a specification, as a Word (.docx),
  LibreOffice Writer (.odt), PDF, text, Markdown or HTML file, read by the language model with the site's map, which
  proposes the tests a tester would make of what it says — each its actions in order, from the site's first page
  after the login, Build making a step of each; no test of the login itself —, naming the site's pages, links, buttons and fields as the
  site does. Word's and Writer's hidden text, deleted revisions and comments are left out; a PDF is read with Apache
  PDFBox (Apache License 2.0), its bookmarks as headings; a scanned or locked PDF is refused, saying why. Tick the
  proposals to keep, then *Build the N chosen tests*: Build makes the first at once, then offers *Build the next test*
  once it is done, until every one chosen is built; each goes in the document's suite. *Edit* adds the actions a
  model left out; *Starts after* begins a test with the steps of a saved one; a model under 7B is said to leave
  actions out.
  A model not on this computer (Claude, or a server at another address) is sent the document only once you let it.
- **The other views refuse in French too**: what Tests, Suites, Runs, Sites, Demos and the language model refuse when
  you ask is said in the page's language, as Build's chat is, and so is why a run ended (stopped, skipped, no test
  ran), kept with the run. Still in English: the notes of work under way (a model's import or download, a site map's
  analysis, a test left out of an import), the details of a damaged model pack, javac's diagnostics and the
  terminal's commands.
- **A user manual** ([doc/USER-MANUAL.md](https://github.com/j4ckk0/JTests/blob/main/doc/USER-MANUAL.md), also
  *Help ▸ User manual…*): what to do, task by task, from installing JTests to running its tests in a CI job. The user
  guide stays the reference.
- **Every list can be ticked, all at once too**: Suites, Sites, Runs, Demos and the integrated models, as Tests
  already could, each with a box that ticks every row shown. Tick some to delete them in one go, and in Suites to
  export them; a site that still has tests is refused, the sites before it deleted, the list read again. A run ended can be deleted, from the list or its
  page, its screenshots with it; one under way cannot. A document's proposals can be chosen all at once.
- **What a failed step leaves**, under it in **Runs** and in the bug report: what it expected and what happened, the
  page's address and title then, its screenshot, what the browser told until then (console errors and warnings, page
  errors, requests failed or refused, each with its step), the Java stack trace, and the **trace** of the steps after
  the login up to it, shown in Playwright's Trace Viewer on this computer (an origin of its own, never JTests' page's)
  or downloaded. The login is never recorded, and JTests scrubs it from the trace and the logs — as typed, in JSON, in
  an address, in base64 — before anything shows them; the trace keeps the pages as the site showed them, its cookies
  included. A ready-to-run suite's runs leave their screenshots only.
- **Build's chat**:
  - a check of what an element is called for a screen reader — the cart button's *Cart, empty* — checks that label,
    which holds only while the cart says so: it was read as the button's text, which it is not, and failed for ever,
    said to be the site's fault;
  - when the chat asks about a step (an element with none of your words, a check kept that fails), the messages sent
    meanwhile wait for your answer — *yes* goes on, *undo* takes the step back first —, never built on a step you may
    take back;
  - the model's answer is refused, and the model asked again, when it goes to the page already shown (*go to the lamp
    page* where there is none), when it is captioned as an earlier step that does something else, and when it ticks
    what is no checkbox (*check that the cart counts 1* read as a tick of the cart's button);
  - why a check does not hold is said in the page's language: its element is not on the page, or several are, its
    text is another, it is hidden; a check asked as a step's expected result that does not hold is said so, never *verified*;
  - a step that goes to an address showing a blank page is said so, as one showing a page not found is, in the page's
    language too, and the site's map does not learn that page;
  - a CSS selector the model writes that the browser cannot read is refused and asked again: it stopped the work;
  - a check of something the page lacks, kept as what the site should do, no longer stops the work after 15 s: its
    highlight showed its element, and waited for it;
  - a new test's first message can be undone too, leaving the test new again.
- **Stop on a run under way stops its JVM and its browser too**: it was marked stopped, but its tests went on in their
  browser until their end.
- **A greyed Demo says why** it waits (a message JTests works on, a showing, no test chosen, no actions yet), and Build
  reads its state again when you come back to the page.
- **Getting a model**: JTests comes without one. The simplest is Ollama (https://ollama.com/download) running
  `qwen3:1.7b`. Without Ollama, *File ▸ Download a model…* fetches llama.cpp and Qwen3-1.7B from their authors; or
  download them yourself and import them, in this order (*File ▸ Import a model…*): llama.cpp's archive for your
  platform from its [release b10896](https://github.com/ggml-org/llama.cpp/releases/tag/b10896) (MIT), then the model,
  [Qwen3-1.7B-Q8_0.gguf](https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/90862c4b9d2787eaed51d12237eafdfe7c5f6077/Qwen3-1.7B-Q8_0.gguf)
  (1.83 GB, Apache 2.0, from [Qwen's page](https://huggingface.co/Qwen/Qwen3-1.7B-GGUF)). JTests publishes no model of
  its own. [Language models](https://github.com/j4ckk0/JTests/blob/main/doc/MODELS.md) says which suits your computer.

## 1.6.0

- **A model that writes on without stopping is stopped far sooner** than the 3-minute limit: on a laptop's processor
  alone, after about 45 s for a question or a step. JTests now tells an Ollama, llama.cpp or other OpenAI-compatible
  server the most each answer may take: a question's answer 512 tokens, a step 512, an edit of the steps 2,048, a
  page's description 2,048, a site's page names 3,072 — each well above the longest answer it asks for. In *Ask a
  question*, qwen3:1.7b twice ran on past 2,000 tokens on one question, where its answers take 30 to 240. An answer
  stopped there is refused with its reason, never shown as an answer.
- **A check you ask for is what the site should do**: *check that…*, *after step 4: verify that…* is written as
  you say it, even when the site does not do it now — a defect, or a feature not yet there —: Build keeps it, marks
  it *fails on the site* with the browser's reason, says so in the chat, and goes on building past it, a check never
  changing the page. A run of the test stops there until the site passes it. Before, Build kept only the checks the
  site passed, and a check whose element was missing was refused. The model is told so too. So is a step's own check
  asked for (*step 4 should check: …*): kept as the model wrote it, where another that held was looked for, then the
  step's own kept. A check the model adds by itself is still asked again when it fails; when Build plays the steps
  again, a check that fails is stepped over and marked, where it stopped there.
- **The chat's read-back of a change in lines**: several steps listed one a line, its doubt and its question each on
  a line of its own; *remove all steps* is no longer doubted for naming no step's words.
- **Demos**: the movie kept to part of the window, so that its conversion stays in sight.
- **A demo is filmed in Demos**: *+ New demo* chooses the test, the movie's format and the pace, then *Play and
  film* plays the demo in a browser window and films it; Demos follows it — *Stop* ends it there, *I am logged in*
  goes on after a login by hand —, and opens its movie once written. Build's *Movie…* is gone: after a demo, it
  stayed greyed until the demo's bar was closed, and seemed not to work.

## 1.5.0

The integrated model in one step: JTests downloads llama.cpp and Qwen3-1.7B from their authors, checks them, and runs
them, with nothing else to install.

- **Download a model**: *File ▸ Download a model…*, or *Download a model…* in *Language model*. It says first what it
  will fetch, from where, under which licence, and the disk it takes. llama.cpp b10896 for Linux or Windows comes from
  its GitHub release (17 MB, MIT), Qwen3-1.7B (Q8_0) from Qwen's Hugging Face repository (1.83 GB, Apache 2.0).
  Every file comes over HTTPS and is checked against the SHA-256 of the one JTests was tried with: one that differs
  is refused, never run. *Cancel* keeps nothing half-fetched.
- **Offline**: import llama.cpp's own release archive (`llama-b10896-bin-ubuntu-x64.tar.gz`,
  `llama-b10896-bin-win-cpu-x64.zip`), then a GGUF model, each downloaded by you; no model pack is needed. Their
  licences are installed with them.
- **Build says when a step may not be what you meant**, and keeps it: *undo* takes it back. A click or a fill on an
  element that has none of your words — *Step 4 acts on css "#product" (textbox "Product"), which has none of your
  words* —, and a step that goes to an address showing a page not found, or the same page as another address the test
  went to — *Step 5 goes to /contact-us, which shows the same page as /home*.
- **"Send the message" clicks Send**: the page's elements put first for the model read a French word as its English
  one, *envoie* as *send*, the element the request's verb names first; and the model is told never to make up a value
  to type. qwen3:1.7b now sends the message 4 times in 4, from none; qwen2.5:7b still types one of its own.
- Steps named together by names joined by "and" — *remove the template and reference steps* — are a change of the
  steps, not steps to add.
- **The site's map goes four links or buttons deep, and changes nothing on the site**: *Analyse the site* fills a
  form's fields with plain values (*Test*, `test@example.com`, today's date…) and presses the buttons that show more
  — *Add a section*, *Choose a template* —, a sub-form's too, each once for the whole site; never the one that sends
  the form, nor a button that would delete or publish. Once logged in, its browser sends the site nothing but reads
  (GET, HEAD, OPTIONS): anything else a button would send is stopped, and the map says so beside the form. A form
  that asks for a password or a file is left alone.
- **Tests, demos and movies from the terminal**: `./jtests.sh run SITE TEST|SUITE... [--watch]` runs saved tests or
  a suite and lists each one's result; `demo SITE TEST` plays a test's demo in a browser window; `movie SITE TEST
  [--format gif|mp4|webm] [--out FILE] [--headless]` films it into the exports folder. The exit status says how it
  went (0 passed, 1 failed or stopped at a step, 2 a wrong command line, 3 it could not run). A site's login comes
  from `JTESTS_USERNAME` and `JTESTS_PASSWORD`, else is asked in the terminal, and is never kept.
- **The page in English and French**: *Settings ▸ Language*, else your browser's language.
- **The chat in English and French**: what Build says, reads back and refuses, and the demo's messages, in the page's
  language — the chat's earlier lines too, once you change it. The commands the French help suggests are all read as
  such (*montre-moi les étapes*, *affiche les étapes du test* too). Still in English: the steps' captions, which the
  model writes; the action and element a step names (*click link "Orders"*); the browser's own words when a step fails;
  the other views' messages from the server.
- **Demos**: a view of the demos' movies, beside Tests, Suites and Runs. Each is played in the page, downloaded,
  deleted, or converted to GIF, MP4 or WebM by FFmpeg, which is downloaded or chosen there too; *+ New demo* opens a
  test in Build with *Movie…*. A movie is written under a name of its own until it is whole, so that the list never
  shows a part.
- **Build without a model**: *Send* works with no model chosen. What the chat reads itself is done (*remove step 3*,
  *undo*), and with *Let me show you*, the step buttons, *Demo*, *Movie…* and *Test*, a test is made and played
  without one; steps to add in words are refused at once, saying a model is needed, before the site is opened.
- **Ask a question**: above the chat's message box, *Ask a question* beside *Build the test* asks about the site or
  about JTests and changes nothing — *what is on the basket page?*, *how do I export my tests?*, *comment lancer une
  suite depuis le terminal ?* The model answers from the page open (its accessibility tree, scrubbed), the site's map
  and the user guide's passages the question names, and the chat says which one; *Make it a check* puts a check the
  answer suggests in the message box, to read before it is sent. Without a model, the guide's sections are named. A
  question typed in *Build the test* is no longer made steps of — the 40 questions written to try it, in English and
  French, all were before —: *Ask it as a question* is offered; a change typed in *Ask a question* is offered back to
  *Build the test*.
- **Let me show you**: a button beside the chat's *Send*, ready as soon as a test is chosen — asked while JTests works,
  it is taken after, as a message is —, or *let me show you* / *je vais te montrer* in the chat, opens the site in a
  window where the test's last step leaves it, and each thing you do there — a click, a field filled, a choice, a box
  ticked — becomes the test's next step, saved at once; Alt+click a text to check it is shown. Passwords are never
  recorded. *Done* plays the test again out of sight to see the steps work; one *undo* takes the whole showing back.
- **The chat reads more of the ways people say a change**: French verbs said to *tu*, to *vous* or in the infinitive
  alike (*enlevez*, *mettez*, *effacer*), more verbs (*erase*, *efface*, *retire*, *vire*, *place*, *permute*), *yes* in
  a few words (*yes, do it*, *oui vas-y*), *no* with a reason (*no, leave it as it was*), *undo* in words (*take that
  back*, *annule ma dernière modif*), *step 3 and step 5*, *après la 6*, *add a step after step 4: …*, *between steps 3
  and 4: …*, *do step 3 twice*, *rename step 4 to "View cart"*, *make step 6 verify that …*, *à l'étape 6, vérifie que
  …*, *don't check step 7 anymore*, *what is step 4 for?*, *what's in the test so far?*, a value without its quotes. A
  step named by its place (*the second step*, *la troisième étape*) is the list's, said back for a yes, as you may count
  your own steps only. A sentence about a step's number that is no form of the chat's (*step 6 should come before step
  4*, *I don't need step 3 anymore*), or whose verb is misspelt (*remvoe step 3*), goes to the model as a change, never
  as steps to add; *first of all, …*, *put the search before the login*, *do the search twice* are asked about; *ok so
  …*, *bon alors …*, *actually, …* are read past; *what does the borrow step check?* is answered; *hello*, *thanks!*,
  *what can you do?* get a short answer and add nothing. Measured on a corpus of sentences in English and French, each
  with where it should go (`ChatCorpusTest`): of 127 written by an agent that never saw the code, 88 went where they
  should before, 99 after a first round of fixes; a second set of 120, written after the second round for a library's
  test, got 98, and after a third round, all but one, off-topic; a third set of 126, for a webmail, written during that round, gets 112 —
  the chat reading by itself none wrong, the rest mostly sentences still taken as steps to add.
- **A demo as a movie**: *Movie…*, beside *Demo*, plays the demo filmed from its start, then writes it into the
  exports folder and gives its link to download. JTests writes an animated GIF itself, with the Java runtime alone;
  MP4 and WebM are written by an FFmpeg, which JTests runs and never carries, asking for no codec: the movie is
  written with that FFmpeg's own, under its terms. The FFmpeg used is the one the user chose in the dialog, else the
  one JTests downloaded on their request — FFmpeg 9.1, BtbN's LGPL build, pinned and checked by its SHA-256, its
  program and licence kept in `~/.jtests/ffmpeg/`; its MP4 has no H.264, for players such as VLC, its WebM plays in
  browsers too —, else the one on the PATH; a link opens ffmpeg.org's download page. The frames come from
  Playwright's screencast, which needs no FFmpeg; a demo is filmed 20 minutes at most. The movie shows the pages as the
  browser shows them — a username a page shows, never a password it masks —, which the dialog says.
- **Changes said by a step's words**: a change said of a step by its words or its place — *take out the dates*, *vire
  la réservation*, *swap the dates and the search*, *remonte « mes réservations » tout en haut*, *the search should be
  for Marseille*, *before the booking, add a step …* — is asked about (*a change, or steps to add?*) instead of being
  added as steps; a thing taken from a place on the page (*remove the backpack from the cart*), the next step, and steps
  after the last are still added. *Run the test* says where Build's *Test* button is. What the model reads is checked
  more: a move that would change nothing (*move step 3 before step 4*) is refused, and a reading that leaves out a step
  the sentence numbers (*l'étape 1 à la fin* read as step 7 moved), a rename from a sentence that names nothing, one
  change read of several asked, or a quoted text the model does not keep (it translated « Réservation confirmée » into
  *Booking confirmed*, which the page never shows) is said back with a doubt. Measured with qwen2.5:7b on a fourth set,
  99 changes to a hotel booking's test written by an agent that never saw the code, each asked three times: 51
  sentences never reached the model, and of the 112 readings that did, 76 were right and 24 wrong with no doubt. After
  this round's fixes, once each on that same set — read to make them, so no longer a measure of new sentences: 6 still
  become steps, 63 are read right, 15 doubted, 15 wrong with no doubt, 6 of those the right edit in other words.
- **More said in other words**: *hello, what can you do?*, *nope, not that one*, *I'd rather log in myself, there's a
  captcha*, *why is there a step 5?*, *l'étape 1 sert à quoi ?*, *explain the last step*, *c'est quoi les étapes ?*,
  *at step 7, open All tickets instead*, *tu pourrais enlever l'étape 3 ?*, *envoie l'étape 4 à la fin*, *steps 4 and 5
  should each check: …* are read by the chat itself; a step's words in French find its English (*titre*, *catégorie*,
  *envoi*, *création*). An edit the model reads is said back with a doubt when the sentence names the login and the
  edit reads other steps, or names by words no step has the steps it takes out, moves or swaps. Measured on a fifth
  set, a helpdesk's test written from the user guide alone: of its 120 sentences, 93 went where they should before,
  114 after; of its 100 changes, read by qwen2.5:7b three times each, 130 of 152 readings were right and 8 wrong with
  no doubt before, 129 of 146 right and 3 wrong after — read to make the fixes, so no longer a measure of new
  sentences.
- **A change said in yet other ways**: *the date step isn't needed*, *l'avant-dernière ne sert à rien*, *the search
  doesn't have to verify anything*, *make sure the train choice checks …*, *the date step, can you remove it*, *remove
  everything from the train choice onwards*, *…, not Lyon Part-Dieu*, *… as the departure instead*, *between the
  departure and the arrival, …* are asked about instead of being added as steps; *cut the last three steps* is read as
  *remove …* is. What the model reads is checked more: a rename to the name the step has, and a value replaced that
  only a caption says, are refused; a reading is doubted when another step has more of the sentence's words, when it
  puts a step next to another than the one named, or leaves out one of two steps named together. Measured on a sixth
  set, a train booking's test written from the user guide alone: of its 120 sentences, 111 went where they should
  before, 115 after; of its 100 changes, read by qwen2.5:7b three times each, 117 of 200 readings were right, 16 wrong
  with no doubt and 29 never read as a change before; after, 181 of 248 right, 5 wrong with no doubt, 4 never read as
  a change — read to make the fixes, so no longer a measure of new sentences.
- **Steps named from the end, and changes said in still other ways**: *the last two steps*, *les deux dernières
  étapes*, *the one before last*, *l'avant-dernière étape* are numbered by the chat itself before it reads the
  sentence, so *lose the last two steps* and *échange les deux dernières étapes* are no longer the model's to count;
  *would you mind swapping …*, *the title of step 5 should be: …*, *make steps 6 and 7 each check that …*, *les étapes
  4 et 6 doivent vérifier : …*, *start the test by …* are read too. Asked about instead of added as steps: *I don't
  want the servings step anymore*, *we don't need to verify that …*, *forget about the checks*, *right after the
  search, …*, *the two steps are the wrong way round*, *stop the test after …*, *fais passer … en dernier*, *fais
  l'étape … deux fois*. Said back with a doubt: a check dropped when the sentence speaks of no check (*drop the
  clearing at the end*), a new step that does what a step does already (a move, likely), a new name the sentence
  never says (the model translated it), *the first and the last steps* read without step 1; a move next to a step
  past the last is refused. Measured on a seventh set, a recipe site's test with no login, written from the user guide
  alone: of its 120 sentences, 109 went where they should before, 115 after; of its 100 changes, read by qwen2.5:7b
  three times each, 117 of 216 readings were right, 27 wrong with no doubt and 23 never read as a change before;
  after, 162 of 228 right, 5 wrong with no doubt, 5 never read as a change — read to make the fixes, so no longer a
  measure of new sentences.
- **The login and the site's opening named by words, checks named before their step, steps replayed**: *remove the
  login*, *supprime la connexion*, *the step that opens the site*, *l'ouverture du site* name steps 2 and 1, which the
  chat refuses to change — *remove the login* was added as a step. Read by the chat itself: *also verify the total at
  step 8*, *fais vérifier à l'étape 5 que …*, *replay steps 5 and 6*, *rejoue les étapes 5 et 6*, *supprime tout ce
  qui suit l'étape 6*, *move step 9 right after step 5*, *commence le test en …*, *… dans tout le test*, *let me show
  you how to do it*, *I'll log in by hand, the site asks for a code*. Asked about instead of added as steps: *we
  should choose the seats before the number of tickets*, *make the search press Enter instead of clicking*, *the
  basket step shouldn't check anything*. Said back with a doubt: a check of step 6 read when the sentence adds one
  after it, and a step named by its words but left out of what was read (*switch the tickets and seats steps* read as
  steps 5 and 7). Measured on an eighth set, a concert-ticket site's test with a login, written from the user guide
  alone: of its 120 sentences, 111 went where they should before, 116 after; of its 100 changes, read by qwen2.5:7b
  three times each, 142 of 204 readings were right, 14 wrong with no doubt and 19 never read as a change before;
  after, 159 of 206 right, 6 wrong with no doubt, 4 never read as a change — read to make the fixes, so no longer a
  measure of new sentences.
- **A quicker demo**: 2 s before each step instead of 4 by default, as the terminal's *jtests demo* has (1, 4 and 6 s
  still chosen beside *Demo*), and the pointer reaches each element in 0.6 s instead of 1 s.
- **A value replaced whatever its case**: *everywhere it says backpack, put fleece jacket* changes the check's *Blue
  Backpack* into *Blue Fleece jacket*, the case the step's text gives the word carried over; it was refused, as if
  only captions said it.
- **Why a step failed, said the same everywhere**: a run's detail shows Playwright's own message instead of *Error {*,
  and Build's step marks and the chat no longer cut it at a quote (*Element is not visible: locator('#cart')*).
- An API key goes to a model's server without your click only when the server is on this computer, now checked by
  JTests itself, not by its page; a host named like *127.example.com* is no longer taken for this computer, there nor
  for a download over HTTP.
- **A site's login stays scrubbed in Build**: a test without login steps is played again without the login, and the
  site's username and password were then no longer taken out of what the chat says, of the page a model reads, nor
  of the browser's failures — for a test made before its login was given, from its first message —; nor of a sentence
  said while the site was being opened. They are now, from the moment the login is given; an order's words kept for
  *undo* are scrubbed when it is taken.
- A step after one that did not pass reads *not run* in Tests and Build, as in a run's detail; it read *aborted*.
- *Done*, in *Let me show you*, waits until each thing you did is a step, however many: it gave up after 5 s.
- JTests ended during FFmpeg's download leaves nothing of it in `~/.jtests/ffmpeg/`; a run opened by its link is found
  however many runs came after it.
- A suite's file broken by hand no longer leaves Build and Tests without the site's tests.
- On JToolsFramework 1.8.0.

## 1.4.0

The chat changes a test's steps as you would say it, in English or in French, and says back what it read before
anything is done.

- **Changes of the steps in the chat**: steps removed (*remove steps 5 to 8*, *the last 2 steps*, *everything after
  step 5*), moved (*move steps 5 to 7 after step 2*, *to the start*), swapped, renamed, changed or inserted in words
  (*after step 3: open the cart*), duplicated; a step's check set (*step 4 should check: the cart shows 1*) or
  dropped; a value replaced everywhere (*use “Bob” instead of “Alice” everywhere*); the steps said (*show the steps*,
  *what does step 4 do?*); *undo* and *redo*. Numbers may be written in words, apostrophes and question marks as a
  phone types them.
- **Steps named by their words**: *remove the payment step*, *the step that opens the cart*, *the steps about the
  cart*, *after the borrowing*, *supprime l'étape du paiement*, *ne vérifie plus la page du livre* — when the words
  name the steps clearly, JTests numbers them itself; else the model reads the sentence as one change of a closed
  set, which JTests checks against the test. Either way the chat says what it read — *I read: “remove step 7” (step
  7: Pay). Do it?* — and does it only on *yes*.
- **Doubts said before the yes**: when the step read has none of your words while another has some, when it is
  another kind of change than your verb asks, or on the other side of the step your sentence names. A sentence that
  may be a change of the steps or steps to add — *look for Foundation instead of Dune* — is asked about first.
- Several checks in one sentence — *add a check after every step* — are said back together and found in one play of
  the test; undone as one.
- The words tests use most are read in French as in English: *panier* is the cart, *paiement* the payment.
- **Export as a Playwright Test project** in TypeScript: each test JTests wrote from its plan, as a spec, step for
  step; `npm install`, then `npx playwright test`.
- **Your tests add to the site map**: a page a step reaches in Build behind a button or a form is added with the
  button that leads there, and kept by the next analysis. The analysis opens a site's menus and tabs for their links.
- **The way home from any page**: the model is told the page the test starts on, after the login, so *go back to the
  home page* goes there from a page without the site's menu — where both small models tried went to another page
  the map knew.
- **No model packs**: JTests publishes no model, nor llama.cpp to run one; Ollama runs the same model. The README's
  *Quick start* and doc/MODELS.md say how to get it, in three steps: install Ollama, `ollama pull qwen3:1.7b`, choose
  it in *Language model*.
- doc/USER-GUIDE.md (each mode and view, the workspace, export and import) and doc/BUILDING.md (the build, and the
  trials that measure on real models the chat's reading of a change, `EditTrialTest`, and Build's step finding,
  `BuildTrialTest`).

## 1.3.0

- **One way to list, choose, create and delete**: Tests, Suites, Sites and Runs each show their list at the left —
  *+ New …* at its top, a filter once it is long — and beside it the item chosen, at its own address (`/suites/Smoke`):
  its name and state, then its actions, the main one first and *Delete* last. *Delete* asks again in the page, as
  everywhere in JTests. In Tests, tests checked are run, exported, made a suite of or deleted together; a test opens
  in Build. A new suite's name is checked by the server as it is typed, and a creation never replaces a suite.
- **A File menu**: *Import tests…*, *Export tests…* and *Import a model…*, each a dialog over the view you are on; the
  views' own buttons open the same dialogs. The export starts with what the view has chosen.
- **The tests go where the site is**: a saved test opens the site at `JTESTS_SITE_URL` (else the address it was made
  with), and goes to each of its pages at its path there, so that a suite built on one environment runs on another. In
  JTests, Build, Demo and the runs follow the site's address as *Sites* gives it, and a test JTests wrote, nobody
  having edited it since, is written again for it before its next run.
- **Export and import**: a site's tests and suites exported as a JTests file (readable JSON: plans, and the Java of
  the tests written or edited by hand; never a login), or as a Maven or a Gradle project to open in IntelliJ IDEA or
  Eclipse and run with `mvn test` or `gradle test`, or as a **ready-to-run suite** for this computer's platform (Linux
  x64 `.tar.gz`, Windows x64 `.zip`): the tests compiled, with a Java runtime, Node.js, JTests' runner and their
  licences — unpack it and run `run-tests.sh` or `run-tests.bat` where nothing is installed but Chrome or Edge; it
  prints each step's result, writes `reports/report.md` beside the failed steps' screenshots, and exits 0 when every
  test passed, 1 otherwise, for a CI job. JTests writes it into `~/.jtests/exports/` and the browser downloads it. A
  JTests file imported into a site after a preview, its plans written for the site's address, Java written by hand
  only if you say you trust where the file comes from.
- **The archives carry no model, and JTests imports one**: *File ▸ Import a model…* takes a model pack, or a GGUF
  model of your own, by its path on this computer (typed, or found with *Browse…*): a pack is checked — this
  platform's, every file against its SHA-256 — and unpacked into `~/.jtests/llm/`, a GGUF checked to be one and copied
  into `~/.jtests/llm/models/`, to run on the llama.cpp a pack brought; the import shows how far it is, and *Cancel*
  stops it, nothing kept. The models imported are listed in *Language model*, to use or delete; a model in `llm/`
  beside JTests' jar (a 1.2.0 with-model distribution's, copied there) is listed too. **The model packs themselves are
  not published with 1.3.0**: llama.cpp's server carries a web page built from JavaScript libraries, and its CPU
  libraries Mozilla's llamafile code, whose notices a pack must carry first (doc/MODELS.md). Meanwhile, Ollama runs
  the same model. The 1.2.0 with-model archives, which lacked the same notices, are withdrawn from the releases page.
- *Help* opens JTests' NOTICE and doc/COMPONENTS.md, on GitHub: each component, what it is for, and its licence.
- Fixed: a test that logs in by hand, run without a window, no longer counts as passed; and a run where a test did
  not run — skipped, or aborted — is not passed, as a ready-to-run suite says it too.
- Fixed: a site's address holding a login (`user:password@`) is refused, and one saved before has the login taken out
  of it: it went into the tests' files, the runs and the log. Give the login for the session instead.
- Fixed: the integrated model's server, once stopped for an import or a removal, no longer starts again for a
  question under way; when it cannot start, JTests says why as the server does — a missing library (on Linux it
  needs OpenSSL 3 and libgomp), not memory alone.
- Fixed: a model pack whose install fails half way puts the previous pack back as it was.

## 1.2.0

One page, **Build**, in four boxes: the site, the test, the chat, and the test's actions, with **Demo** and **Test**
beside them. And **site maps**, for the model to know a site's pages.

- **Build**: choose the site, then a test or a new one (its name checked as you type), and say in the chat what it
  should do. Each line, or numbered item, of a message adds one step: an action the model finds on the page, and its
  expected result, checked there. JTests works out of sight and says in the chat what it does. Before adding, it plays
  the test's steps again from the start. Opening the site is step 1, the login step 2; every step is saved as it is
  added.
- The steps change in the chat (*remove*, *move*, *change*, *rename step N*, *log in by hand*) or with a selected
  step's buttons; the last step can be deleted, the login switched to one done by hand. A message sent while JTests
  works is enqueued; **Stop** stops at once, the model's answer under way given up.
- A message that stopped for want of the site's login goes on once the login is given.
- **Demo** plays the test in a window from its start, at once: the login typed, a pointer going to each element, each
  step highlighted, a pause of 1 to 10 s before each; **Pause**, then **Next**, for one step at a time; the window
  brought to the front.
- **Site maps**: *Analyse the site* (in Sites and Build) follows the site's links out of sight — the links a script
  follows are clicked; never a button, a form, nor a link like *Log out*, *Reset* or *Delete*; 30 pages, 3 links deep,
  3 minutes at most — and writes the site's `site.md`: each page, what it shows, where its links lead. Then the
  language model says, in a short question per 15 pages, what each page is for and what people call it. Your notes in it are
  kept, and given to the model. At each step the model gets the part of the map that matters; against a complete map,
  an address the site does not have is refused, with its pages. The analysis asks for the site's login when none was
  given; a page whose address shows the login is left out.
- The model reads the elements of the page a step can act on, each with a selector, those whose words match the
  request first, and what the last step changed on the page.
- The test chosen on each site is remembered while JTests runs; after a restart, Build opens on no test.
- *Open the site* opens it in a new tab of your browser; the site's login and its map show as green badges once given.
- JTests refuses to build, show, run or map a test of its own page.
- Ollama's qwen3 models answer without their thinking aloud (`reasoning_effort: none`): much faster. On a computer
  without a graphics card, qwen3:1.7b answers within the 3-minute limit where qwen3:4b does not.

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
