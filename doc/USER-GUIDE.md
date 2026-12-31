# JTests — user guide

How JTests works, view by view, and everything it keeps or sends. The [README](../README.md) says what JTests is for;
[the user manual](USER-MANUAL.md) says what to do, task by task.

## Its three modes

It works in three modes, from one page, **Build**:

- **Build**: choose the site and a test, or create one, then say in the chat what it should do: *“add the backpack to
  the cart”*. Each line, or numbered item, of a message adds **one step**: an action the model finds on the page, and
  its **expected result**, which JTests checks there. JTests works out of sight and says what it does: it opens the
  site (step 1) and logs in (step 2), and before adding a step it plays the test's steps again from the start. When
  the model clicks or fills an element that has none of your words, the step is added and the chat says so — *Step 4
  acts on button "Save", which has none of your words: if it is not what you meant, say undo.* The messages you sent
  meanwhile then wait for your answer, so that none is built on a step you take back: *yes* goes on with them, *undo*
  takes the step back first, any other message is taken first as your answer. The model is asked again when it goes
  to the page already shown (*go to the lamp page* where there is none), captions a step as another one that does
  something else, ticks what is no checkbox, or does what the element does not take: a text typed in a button, a click
  on a list of choices. The chat also warns of a step that goes to an address showing a page
  not found, a blank page, or the same page as another address the test went to — *Step 5 goes to /contact-us, which
  shows the same page as /home*. **A check you ask for is what the site should do**: *check
  that the cart shows 1*, *after step 4: verify that the total is 12 €* is written as you say it — a check of what an
  element is called for a screen reader, the cart button's *Cart, empty*, checks that label, since the page does not
  show it as text —, even when the site
  does not do it now — a defect, or a feature not yet there. It is kept, marked *fails on the site* in the steps
  with the reason (the element is not on the page, its text is another, it is hidden), and the chat says so — *Step 5 checks what the site does not do now: … The check is
  kept as asked: the test fails there until the site does it.* Build goes on past it: a check never changes the page,
  so the steps after it are still built; a run of the test stops there, the steps after it *not run*, until the site
  passes it. If the check itself is wrong, say *undo*, or change the step. This holds for a check asked in a line of
  its own (*check…*, *verify…*, *make sure…*, *vérifie…*) and for a step's own check asked for (*step 4 should check:
  …*); a check the model adds by itself and that fails is asked again, never kept. A text the page writes in two pieces side
  by side, or with a tag inside, is found as you read it. When Build plays the steps again,
  any check that fails is stepped over and marked. A demo stops at a check that fails, as a run does. Change
  the steps in the chat, in English or French, a *please* or a *s’il te plaît* welcome — *could you remove step 5?* too —, the step numbers in figures or in words up to twenty
  (*remove the last two steps*), or with a step's buttons:

  | To | Say |
  |---|---|
  | remove steps | *remove step 3*, *remove steps 5 to 8*, *remove steps 5, 6 and 8*, *remove the last 2 steps*, *remove everything after step 5* |
  | move steps | *move step 4 before step 2*, *move steps 5 to 7 after step 2*, *move step 6 to the start* (or *to the end*), *swap steps 3 and 4* |
  | insert steps | *after step 3: open the cart*, *before step 5: check the cart shows 1*, *at the start: accept the cookies* — the model finds them there, and the steps after them are played again |
  | change a step | *change step 3: click the cart instead*, *rename step 3: Open the cart* |
  | a step's check | *step 4 should check: the cart shows 1* (or *check at step 4: …*) — the step is done again out of sight, and the model writes the check; one the site does not pass now is kept all the same, marked *fails on the site* —, *drop the check of step 4*, *drop the checks of steps 4 to 6*; a check of its own goes after a step: *after step 4: check the cart shows 1* |
  | a value | *use “Bob” instead of “Alice” everywhere*, *remplace « Alice » par « Bob » partout* — whole words, in every step that types, chooses or checks it — a check's text on the page too — and in their explanations; what a step clicks is left as it was, and the test is then played to see its steps still work |
  | repeat steps | *duplicate step 4*, *repeat steps 3 to 5* — done again right after the last of them, with their checks; the test is then played to see its steps still work |
  | look | *show the steps*, *what does step 4 do?*, *what does the borrow step check?* — the chat answers, nothing changes; *hello*, *thanks!*, *what can you do?* get a short answer |
  | the login | *log in by hand* |
  | take back | *undo*, *redo* |

  In French, say them to *tu*, to *vous* or in the infinitive: *supprime*, *supprimez*, *supprimer l'étape 3*. A step
  named by its place — *the second step*, *la troisième étape* — is the list's, step 2 or 3, said back for a *yes*
  first, as you may count your own steps only.

  **In French, with a small model**, a short request is put in English first, by that model, before it looks for the
  step. The chat keeps your words, and a value to type is typed as you wrote it: put it between quotes when it could be
  read as a word.

  **Which element a step takes.** Name the field, the button or the list as the page does, and what goes in it: *set lea
  as the username*. JTests asks the model again, once, when its step fills another field than the one you name, leads to
  the page already open, or, being the first step of your request, has none of your words. It then tells the model what
  the page has of them, a list's options included: *make it a DNS check* finds the list that offers *DNS*. The model
  may answer the same step again; it is then taken, and the chat says when it has none of your words. A value you type in
  a field you name keeps the capitals you wrote.

  **What a step types.** A date or a time is written the way its field takes it: 14/03/2021 becomes 2021-03-14 in a date
  field. One that can be read two ways, 03/04/2021 in an English sentence, is asked again. *Replace 14/04/2027 with
  21/04/2027* finds the date however its field writes it. A step that types, chooses or ticks and has no better check is
  given one: the field holds the value, the option is chosen, the box is ticked — never for the login or a password.

  **Logging in.** A dialog over the login form, a welcome or a choice of cookies, is closed first, as a step the test
  repeats; JTests accepts nothing for you, so a dialog that can only be accepted stays open. A site that makes its fields'
  ids up at each load is logged in to all the same. A test saved by an earlier JTests that no longer logs in there keeps
  its old steps: build it again.

  **Ask a question**, above the message box beside **Build the test**, asks about the site or about JTests and
  changes nothing: *what is on the basket page?*, *is there a promo code field?*, *how do I export my tests?*,
  *comment lancer une suite depuis le terminal ?* The model answers from the page open in the browser (its
  accessibility tree, the site's login taken out), the site's map (*Analyse the site*) and the passages of this guide
  the question's words name — nothing else —, and the chat says which one it answered from: a small model may answer
  wrongly, so check it there. An answer about what the site shows may come with **Make it a check**: that check, put
  in the message box in *Build the test*, to read before you send it. Without a model, the chat names the guide's
  sections that speak of it. A question asked in *Build the test* — *is there a search box?* — is never made steps
  of: the chat offers **Ask it as a question**; a change asked in *Ask a question* — *remove step 3*, *click the
  cart* — is offered back with **Do it in Build the test**. Questions about the steps — *what does step 4 do?* — are
  answered in either.

  *Undo* takes back the last order that changed the test — however many steps it added —, again and
  again, and *redo* does it again; once the test changes on its own page, or another test is opened, there is nothing
  left to undo. A change of the steps JTests cannot read by itself — *remove the steps about the cart*, *swap the
  first step with the last one*, *the borrow step should press Reserve instead*, *no need to check the loan anymore*,
  *add a step before logging out: open the profile* — is read by the model as one change, never as steps to add, and said back: *I read:
  “remove steps 3 and 4” (step 3: Open the cart; step 4: Check the cart). Do it?* It is done on *yes* (*oui*, *ok*),
  as if you had typed it — the chat shows the order it stands for —, and dropped on *no*, *undo*, any other message,
  or when the test changed since. A step your words name alone — *the payment step*, *the step that opens the cart*,
  *l'étape du paiement*, or after *before* or *after*: *after the borrowing* — is named by its number first: *remove
  the payment step* is then read by JTests itself as *remove step 7*, said back all the same, and the model, when it
  is asked, is told the numbers. Steps named together — *the steps about the cart*, *les étapes du panier* — are every
  step that has the words: *remove steps 3 to 5*. A check you no longer want — *no need to check the order anymore*,
  *ne vérifie plus la page du livre* — is read as *drop the check of step 7*; *don't check the sent folder*, which may
  mean a box left unticked, is asked about first. A small model sometimes takes the step next to the one you meant:
  when a step it read has none of your words while another step has some, the chat says so — *Step 6 has none of
  your words, step 7 (Pay) has* —; say *no*, then name the step by its number. It says so too when the model read
  another kind of change than your sentence's verb asks — *I read a check, while your sentence says “copy”* —, or
  put a step on the other side of the one your sentence names: *Your sentence says after step 7 (Type the guest's
  name), and I read before it*. The words tests use most are matched in French and in English alike: *supprime
  l'étape du paiement* finds the step *Pay*. A sentence that may be a change of the steps or steps to add — *look for
  Foundation instead of Dune*, *mets la recherche à la fin* — is asked about first: say *change* or *add*. Not one that names something new on the site
  (*call the new page “Shop”*) or says what it should show: that is a step to add. The model
  may read several checks or changes in it, one per step — *add a check after every step* —: said back together —
  checks that all ask the same once: *steps 2 to 7 should each check: what the step did* —, done one after another,
  undone as one; checks alone are all found in one play of the test, as a check never changes the page. When it
  reads no change it can do — edits of different kinds at once, something none of them does — the chat says the
  forms JTests reads. *Stop* stops at once. Each step is saved as it is added.

  **Let me show you** (the button beside the chat's *Send*, usable even while JTests works — it is then taken after —, or *let me show you*, *je vais te montrer* in the chat) lets you do
  it yourself instead: the site opens in a browser window, where the test's last step leaves it — logged in, every
  step played —, and each thing you do there becomes the test's next step, saved at once: a click, a field filled
  (once you leave it or press Enter), a choice in a list, a box ticked. **Alt+click** a text to check it is shown: it
  becomes a check step, and the page does nothing. Passwords, one-time codes and card numbers are never recorded
  (the fields that say so, or are named so): the test logs in with the site's login, given in *Sites*. An element nothing tells apart on the page is not recorded: the chat says so, and you may
  say it in words. While you show, the chat takes only *done* and questions about the steps. **Done** (or *done*, *c'est
  fini*) ends it: the test is played again out of sight, as it will run, to see the steps you showed work there too;
  *undo* then takes the whole showing back at once. Only the window's tab is followed: a popup, a frame, the address
  bar or *Back* are not recorded. The captions it writes are in English (*Click “Save”*): rename a step to say it
  otherwise. Some Linux desktops take Alt+click to move a window: if yours does, give that to another key in its
  settings.
- **Demo**: plays the test in a browser window from its start, at once, 2 s before each step: the login typed, a
  pointer going to each element, each step highlighted with its explanation, then done and its expected result
  checked. **Pause**, then **Next**, goes one step at a time; **Play all** goes on. It is a way to show a person how to
  do it.
- **A demo as a movie** is filmed in the **Demos** view: **+ New demo**, a test of the site, its format and the pause
  before each step, then **Play and film**. The demo is played the same way, filmed from its start — **Stop** ends it
  there, the movie keeping what was filmed —, then written as a movie into the exports folder
  (`<Test>-demo-<date>-<time>.gif`) and opened in Demos, which lists the movies, plays, converts and deletes them.
  JTests writes a **GIF** itself: it plays
  everywhere, in 256 colours, as a larger file. **MP4** and **WebM** need FFmpeg; Demos says which one is used,
  the first of: one you chose (**Use an FFmpeg of this computer…**: its program, or the folder that holds it — JTests
  runs it only once it answers as an FFmpeg does), the one JTests downloaded (**Download FFmpeg**: FFmpeg 9.1, the
  LGPL build by BtbN that ffmpeg.org's download page links, from GitHub, about 59 MB on Linux and 178 MB on Windows,
  taken only when its SHA-256 is the one JTests was tried with, its program and licence kept in `~/.jtests/ffmpeg/`),
  or the one on your `PATH`. **Where to get FFmpeg** opens ffmpeg.org's download page. JTests carries none and asks
  for no codec, so the movie is written with that FFmpeg's own, under its terms; the build JTests downloads has no
  H.264 encoder, so its MP4 plays in players such as VLC and not in web browsers — its WebM plays in both. The movie shows
  the pages as the browser shows them — a username where a page shows it, never a password the page masks —: watch it
  before you share it. A demo is filmed 20 minutes at most.
- **Test**: runs the test as its JUnit class in a JVM of its own, as CI would — quickly, without highlights —, **one
  result per step**. A failure
  leaves, under the step that failed: what it expected and what happened, what the browser was waiting for, the page's
  address and title then, a screenshot of the page, what the browser told until then (console errors and warnings,
  page errors, requests that failed or answered 400 and above — their method and address, never their content), the
  Java stack trace, and the **trace** of its steps after the login, up to this one: **Show the trace** opens it in
  Playwright's Trace Viewer (each action, the page before and after it, the console, the network), **Download the
  trace** saves it (`npx playwright show-trace <file>` opens it elsewhere). The opening and the login are never
  recorded: a failure there leaves no trace. The viewer is Playwright's own, served by JTests on `127.0.0.1` on a port
  of its own, so that the site's pages it shows never run on JTests' page; it opens from this computer only. JTests
  scrubs the login from the trace and the logs before showing them — as typed, escaped in JSON, encoded in an address
  or a form, in base64 —; the trace keeps the rest of what the site showed and sent, its cookies included, and a
  screenshot shows the page as it was. And a **bug report** in Markdown: passed or not, the failing step, what was
  expected and what happened, the steps to reproduce, the page then, what the browser told, the trace's file, the
  stack trace, the site and the browser.

**Analyse the site** maps a site once, for the model to know its pages: JTests logs in out of sight with the login
given for the session and follows the site's links, four links or buttons deep; on a site browsed by buttons, it
presses those of its navigation and its menus, then the others of a page that links to hardly any. It opens menus, tabs and lists for
the links they hold, takes the routes of a single-page application (`#/cart`) as pages, and visits three pages of a
numbered kind (`/orders/12`, a calendar's `/calendar/2027/01/31`). It reads at most thirty pages, near-copies last: the same page
with another filter, one more note of many. It fills forms — with the same values each time: *Test*, `test@example.com`, today's
date, a box checked, a list's first choice — and presses their buttons for the sub-forms and pages they show (*Next*,
*Add an address*), but never the one that sends the form (*Save*, *Send*, *Publish*…), never a form that asks for a
password or a file, and never a link like *Log out*, *Reset* or *Delete*. **It changes nothing on the
site beyond what opening its pages does**: a page sends what it sends on its own while it opens, as it does when you open
it — many sites ask for their data that way, or on a live connection (WebSocket); a site that marks a message read when
it is opened marks it read. Once a page has opened, and so for whatever the analysis clicks on it, only reads (GET)
leave: any other request — a form sent, a script's POST, PUT or DELETE, a message on a live connection — is stopped,
whatever the button is called. A form a page sends by itself is stopped too, and no service worker runs. It writes the site's `site.md`: each page, what it shows — its forms with their fields, a sub-form
with the button that showed it, what a button sent that it stopped (*button "Preview" → POST /reports/preview*) —,
where its links lead, those to a page it had no time to read included; then the language model says what each page is for and what people call it (*products*,
*catalogue*…). What a menu or a button shows only after asking the site for it with POST or on a live connection is
missing from the map. A link to another application on the same computer, on another port, is not followed, and a
language's name (*Français*, *Deutsch*) is not clicked, since a site may keep the language for the account. When the site limits logins, the
analysis waits (*A site that limits logins*, below).

**Your tests add to the map**: a page a step reaches in Build that the analysis could not — behind a button or a form,
a checkout's — is added with the button that leads there, and the next analysis keeps it. A session where you logged
in by hand adds nothing: JTests cannot take a login it does not know out of what the pages show.

At each step the model gets the part of the map that matters — the pages that match the step and the way
there from the page it is on; for a small model, those known only by the links to them too; for a larger one, what most pages
show and where the page open leads —, with your **notes** on the site, and the test's first page,
where it starts after the login: "go back to the home page" goes there from a page without the site's menu. Against
a map that reached every page its links lead to, an address it does not know is refused, but that first page, one a link names, and one you write yourself: *go to
/admin/jobs*.
The map says when it is partial, and why: a page that did not open or lies too deep, menus or links that could not be
tried, nothing found beyond the page after the login. Against a partial map no address is refused. A site mapped by an
earlier JTests is to be analysed again: its map may lack pages, and not say so.

![Build: the site and its map, the test, the chat that built it, and its actions](images/build.png)

JTests also lists your tests with their last result, groups them into suites, and follows each run live.

**The monkey test** (*Tests* ▸ a test ▸ *Monkey test*) plays variants of a test out of sight, in three ways.

**Limit values**: once for each value worth trying in each field it types in or list it chooses from, read from what
the field says it accepts: empty, spaces, the shortest and longest allowed and one character past them (1,000
characters when it sets no limit), accents and emoji, quotes and `<b>`; for a number its minimum and maximum and one
step past them, zero, a negative, a value between two steps; for a date its bounds and a day past them; a wrong
e-mail, address or phone number; a value its pattern refuses; a list's other choices. It never varies the login, a
password, a one-time code, a card's number or a file. Each variant is the test with that one value changed, and stops
at the first step where the site takes it otherwise than the test: another page (another page of the site, status,
title or headings — an id in the address, a number or the value typed in a title or a heading aside), a step that can
no longer be done, a check that no longer holds. The page then says what the site showed there — its messages, the
fields it or the browser refused, a dialog — and offers the checks that held there, each verified first, such as *The
page says “Above your daily limit of”* (a message's words without its numbers, which may change, first) or *“Above
your daily limit of 1000.” is shown*. **Keep as a test** saves that variant cut at that step, verifying the check you
chose, in the suite *<Test>Variants*; a variant the site took as the test is kept whole. Each is named by what it
tries (*PayRentStep3Max*), and a test of that name that verifies something else is never written over. A value the
field would not take as it is (a `maxlength` cuts it) says nothing of the site, and is marked so.

**Other ways** to the test's steps, as people go: a page a link leads to opened by its address (a bookmark, a link
sent by mail — never an order's page, nor one with a query, which this play made), and a form sent with the Enter key
in the field typed in last rather than its button — when the page shows that field in the form that button sends,
and not in a text of several lines. The site should take those as the test: one it takes otherwise is marked *Does
not work this way*, to report rather than keep.

**Random clicks** from up to three pages the test reaches — its first page and others spread over the test —, six
clicks at most on the site's own links, buttons and tabs: never a box nor a switch, nor one *named* like a way out or
like deleting, emptying, cancelling or closing an account — a button named otherwise may do as much. A walk stops at
the first error — a page served with an error status, a script's error, a request refused — and lists the clicks that
led there, *Broke the site at step N*; the errors the test's own pages have already, and another site's (an advert, a
counter), are not counted. The same test walks the same way each time.

Whatever the site did, the errors a variant's pages had that the test's had not are shown too — a script's error, a
request the server refused (*GET /api/receipt → 500*): a site may take a value as it should and fail behind it. The
variants send the site's forms with what they type, and their clicks press its buttons — Pay or Send among them —;
the site may keep what they did — a transfer of 5,000, a name of 1,000 characters: JTests asks once for each site
whether they may, and keeps your answer with the site (asked again when its address changes). Play them on a test
site, or with a test account. A test logged in by hand has no variants: nobody can log in out of sight.

## Download

The releases are on [the Releases page](https://github.com/j4ckk0/JTests/releases). Each archive is a folder to
unpack and run, with nothing to install: it carries its own Java runtime and the Node.js Playwright runs on
([COMPONENTS.md](COMPONENTS.md) says what each part is for, and under which licence).

One archive for each platform, `jtests-<version>-linux.tar.gz` or `jtests-<version>-windows.zip`, about 150 MB:
**Linux** (x64), **Windows** (x64). It carries no language model: you choose one in JTests — Ollama on your computer,
an OpenAI-compatible server, or Claude ([MODELS.md](MODELS.md) says which suits your computer, and how to get it in
three steps). A small model on the processor, such as Qwen3-1.7B, guides simple flows; a larger one, or Claude,
guides better. A 1.2.0 `-with-model` distribution keeps working, and its `llm/`, copied beside a later JTests' jar,
is listed in *Language model* too.

### Requirements

**Google Chrome or Microsoft Edge**, installed in its usual place. JTests drives it, Chrome if both are there, and
installs nothing in it: no extension, no change to your profile (Playwright starts it with a profile of its own).

- **Linux**: `/opt/google/chrome` or `/opt/microsoft/msedge`. A snap, Flatpak or distribution Chromium is not found.
- **Windows**: Program Files, or your user's AppData.

## Install and start

1. Unpack the archive.
2. Start JTests:
   - **Linux**: `./jtests.sh`.
   - **Windows**: `JTests.exe` (no console) or `jtests.bat` (with one).
3. Your browser opens JTests' page at `http://127.0.0.1:8096/`. JTests stops 15 seconds after its last page is
   closed; `--keep-alive` keeps it running.

The page speaks English or French: your browser's language, or the one you choose in *Settings ▸ Language*, which JTests
keeps. The chat speaks it too: what JTests says there, reads back, refuses, and the demo's messages, in the language
chosen, the chat's earlier lines included once you change it, and so does what the other views refuse when you ask.
Some words stay as they came: a step's caption, which the language model or JTests writes, in English; the action and
element a step names (*click link "Orders"*); what the browser says when a step fails (*Timeout 5000ms exceeded*); and,
in English for now, a run's output and report, and the notes of work under way — a model's import or download, a site
map's analysis, a test left out of an import.

The archives are not signed: Windows may warn about `JTests.exe` (*More info ▸ Run anyway*).

## First steps

1. **Sites ▸ + New site**: a name and its address.
2. In the bar above every view, click **No login** and give the site's login *for this session*.
3. **Language model**: JTests comes without one. Install Ollama, type `ollama pull qwen3:1.7b` in a terminal, then
   in *Language model* choose *Ollama, on this computer*, click `qwen3:1.7b` and **Use this model** — the three
   steps of [MODELS.md](MODELS.md#ollama-a-model-on-your-computer-step-by-step). Or choose Claude, with an API key, or
   a server. A JTests started with no model chosen, and an integrated model there, uses it. Without a model, a test
   is built by **Let me show you**, changed by what the chat reads itself (*remove step 3*, *move step 4 before step
   2*, *undo*) and by the step buttons, and played by *Demo* and *Test*, filmed in *Demos*; steps to add in words, and a change
   the chat cannot read itself, are refused, saying a model is needed.
4. **Build**: once per site, **Analyse the site**, for the model to know its pages. Then choose a test, or create
   one (a name such as *AddTheBackpack*), and say in the chat what it should do, a step per line.
5. Beside the list of actions, **Demo** plays the test in a window (**Pause**, then **Next**, for one step at a time);
   **Test** runs it, then shows each step's result and its **bug report**.
6. **Tests**: check tests and **Run** them, with *watch* to see them; the test chosen edits its plan. **Runs**
   follows each run live: each step as it ends, a failure's message, trace and screenshot, and the report.
7. **Suites**: pick tests, put them in order, and save the suite; run it like a test.

No application of your own to try it on? [PRACTICE-SITES.md](PRACTICE-SITES.md) lists sites made for
practising test automation, and the small shop the project's tests drive, which a clone serves on your computer.

![The suites: the list, and beside it the suite chosen, its tests picked and ordered](images/suites.png)

**Tests**, **Suites**, **Runs** and **Sites** show the same way: the list at the left — *+ New …* at its top, a filter
once it is long — and beside it what is chosen in it, at its own address (`/suites/Smoke`): its name and state, then
its actions, the main one first and *Delete* last, which asks again in the page before it deletes. Runs has neither *+
New* nor *Delete*: a run starts from *Run*, and *Stop* ends one under way.

In each list, the box above the rows checks every row shown, or none; with a filter typed, what is done is done to
the rows checked that the filter shows, never to one it hides.

| View | What you do there |
|---|---|
| **Build** | 1. The site: its login for the session, *Open the site* in a new tab, its map (*Analyse the site*). 2. The test: chosen, or created. 3. The chat: what the test should do, a step per line, or a change of its steps; JTests says what it does, and *Stop* stops it; *Let me show you* beside *Send*; *Build the test* or *Ask a question* above the message box. 4. The actions: select one to edit, move, change or delete it; *Demo* and *Test*. |
| **Tests** | The site's tests, each with its last result; *+ New test* (built in Build). Check some to *Run* them, *Make a suite of them*, *Export…* or *Delete* them; *Import tests…* (as *File ▸ Import tests…*). The test chosen beside the list: *Run*, *Open in Build*, *Export…*, *Delete*; the suites that run it; its plan to edit (reorder, explain, delete a step, drop an expected result); its Java source, with Copy and Download. |
| **Suites** | The suites; *+ New suite* (a name, which the server checks as it is typed — a Java class —, a title, tests picked and ordered); a document's tests come from *Documents* (below). Check some to *Export…* or *Delete* them. The suite chosen beside the list: *Run*, *Export…* (its tests with it), *Delete*; its title and tests, *Save*; its JUnit class. |
| **Documents** | The documents read for the site; *+ Add a document* (*Choose a document…*: the document is shown once read). Check some to *Forget the proposals*. The document chosen beside the list: *1. Tick the tests you want* (*Edit*, *Starts after*), *2. Build them* (*Build the N chosen tests*); *Open the suite*, *Forget the proposals* (below). |
| **Runs** | The runs, newest first, each with its result. Check some to *Delete* them, their screenshots with them (a run under way has no box). The run chosen beside the list, live: each step's result as it ends, a failure's message, trace and screenshot, the output, the bug report (Markdown); *Stop* while under way, *Delete* once ended. A test whose last result was a run deleted shows the run before it. |
| **Demos** | The demos' movies in the exports folder, newest first, every site's — those of the site in use marked. Check some to *Delete* them. The movie chosen beside the list: played in the page (an MP4 without H.264 cannot be, in a web browser: download it, or convert it), *Download*, *Delete*, *Convert to another format* (GIF, MP4 or WebM, written beside it by FFmpeg), and FFmpeg's panel. *+ New demo*: a test of the site, its format (GIF, or MP4 and WebM with FFmpeg) and its pace, then *Play and film*: the demo is played in a browser window and filmed — *Stop* ends it there —, its movie opened once written. |
| **Sites** | The sites, the one in use marked; *+ New site*. Check some to *Delete* them: a site with tests or suites is refused, those before it deleted. The site chosen beside the list: *Use this site*, *Open the site*, *Delete*; its name and address; its login for the session (give, change or forget it); its map — analyse it, and *See it*: the pages and your notes for the model —; *Proposed tests*: those its map suggests, to tick and build (below). |
| **Language model** | An integrated model — *Download a model…* (llama.cpp and Qwen3-1.7B, fetched from their authors) or *Import a model…* (llama.cpp's release archive, then a GGUF model, each downloaded by you, by its path on this computer), then *Use it* or *Delete*, or tick several to delete them at once (one carried beside the program has no box) —; Ollama (its address and a model); a server (its address, model and key); or Claude (`claude-opus-5-5`, your API key). |

**Proposed tests**: tests from the site itself. Once a site is analysed, *Sites* ▸ the site ▸ *Proposed tests* lists the
tests its map suggests, under *What users do* — each form filled and sent, then the same with a required field left
empty — and *Pages* — each page opened by its links. No language model is needed: JTests writes them, with the names the
site's map holds. Tick some and *Build the N chosen tests*: JTests does each on the site, out of sight, some ten seconds
each, and saves it only when every step works, each link leads where the map says, and what the test checks is there
after its last step and was not before. The others say why they are not built: analyse the site again when it has
changed. A test that only opens pages is built with the site's writes stopped, but for what a page sends on its own as it opens by its address: a link that does something, starts a job
for one, rather than lead to a page is told so, and does nothing. So is one that sends a form until its page is
reached: only the form then acts on the site. A link whose name holds a number, which often changes
(“Build 7, 2 h ago”), is found by where it leads; in a form's radio buttons, the first choice is made. A page whose
heading is no longer the one the map read — a date, a greeting — is told by the next thing the map holds of it: another
heading, its title, a button or a field; what may change at the next visit — a date, a count, a greeting with your name
— is checked only when nothing else tells the page. The saved test says what it checks. The tests go in a suite,
*Proposed from the site*, and are tests like any other: run, demo, edit, export them. *Stop* ends the building after the
test under way. When the site limits logins, JTests waits as long as it asks and goes on
(*A site that limits logins*, below); a login refused for another reason ends the building, the tests built kept.
Never proposed: a form that asks for a password or a file, or shows a captcha, a way out, what deletes or closes
something.

A test marked *leaves something on the site* creates it when it is built and again at each run; its name ends with a number
drawn at each run (`{{run}}` in the step's value), so that the site never holds it already. JTests does not delete what it
created: use a test site. A test of a field left empty sends the whole form once when it is built, to know that the site
takes it. Such a test checks that the site still asks for the field: it does not tell a refusal from a button that does
nothing. *Ask the model* has the language model chosen say in one sentence what the site is for, from the titles, links
and buttons of its map: it chooses none of the tests.

**A site that limits logins.** Each test logs in, and many sites take only so many logins a minute. When the site
answers a login with 429 (too many requests), the test waits as long as the site asks, a minute when it does not say, then
logs in again, twice at most: the run's output says so. If the site asks for more than two minutes, the test fails and says
why: run fewer tests at once. A login refused without that answer, as a wrong password is, is never sent again, since
that could lock the account. A demo and the monkey test (a test's variants) wait by the same rule, and say so in the
page: *Pause* or *Close* ends a demo's wait, *Stop* the monkey test's. When the monkey test gives a login up, it ends there
and keeps the variants played until then. *Analyse the site* waits likewise, its *Stop* ending the wait at once; when it
gives the login up, or is stopped as it waits, the site's map stays as it was. Build waits as well each time it opens the site and logs in, and says
so in the chat: *Stop* ends its wait. A demo filmed meanwhile shows the page standing still as long as it waited. A run
still ends after 30 minutes, its waits included. The tests JTests wrote have this once
they run again, a suite exported before once it is exported again; a test edited by hand stays as it is.

**Documents**: tests from a document. Under *Documents* in the menu, give JTests a user manual or a specification of the
site, as a Word (.docx), LibreOffice Writer (.odt), PDF, text, Markdown or HTML file. An older Word file (.doc) or an
RTF is saved as .docx or .odt first; a scanned PDF, its text made readable first (OCR); a PDF locked by a password, or
whose author forbids copying its text, is refused. JTests reads what a reader sees: a Word or Writer document's hidden
text, deleted revisions, comments and notes are left out, a PDF's bookmarks are its headings (else its pages). The
language model reads it part by part — a part per heading, the site's login taken out of it first when you gave it
this session (give it before, if the document prints a test account) —, with the site's map: what the site is, and
the pages the part names, so that the tests name its pages, links, buttons and fields as the site does (analyse the
site first: the page says so when it is not). It proposes the tests a tester would make of what the document says —
never of what the map alone shows —, each as its actions in order, between semicolons, from the site's first page
after the login: *Click Add to cart on the Backpack; click the cart; click Checkout and check that “Checkout: Your
Information” is shown*. Build makes a step of each action, the check going with the last. JTests logs in itself
before each test, so no test of the login is proposed (a wrong password, for instance), and a login written as a
test's first action is taken off. It leaves out what a user does not do on a page: the company, prices, the law, how fast the site is. You tick the
proposals to keep — **Edit** on one not built yet changes its actions (one per line: the ones the model left out)
and **Starts after**, a saved test whose steps Build plays first (one written or changed by hand cannot be); with a
model under 7B, the page says it leaves actions out, and that qwen2.5:7b or Claude does better —, then click **Build
the N chosen tests**: Build opens on a new test, named after what the user does,
and sends its actions at once, one per line. Above the message box, Build says where the test stands (*Test 1 of the 4 chosen from
Bank manual.md*); once it is done, **Build the next test** makes the next one, and the last says when every one chosen
is built, with a link to the suite; a test Build could not make is left, and offered again at the end (**Build the
ones left**). As Build saves each one, it goes in the document's suite,
named after the file (*BankManual*, titled *From Bank manual.md*). The proposals are kept in the workspace until you
*Forget* them; the document itself is never kept, nor logged. *Stop* keeps the tests proposed until then, and so does
a reading that ends at 40 proposals: the document says how many of its parts were not read. A small model proposes fewer tests, and sometimes one
step alone or the same test twice: what you tick is what is built. A larger model — Qwen2.5 7B, Claude — proposes
better. A model that is not on this computer — Claude, or a server at another address — is sent the document's text:
JTests asks once before the first.

![A run beside the list of runs: each step's result; for a step that failed, why, and the page when it failed](images/run.png)

## Choosing a language model

Where to download one, and which suits your computer: [MODELS.md](MODELS.md), also under *Help ▸ Language
models to download…*.

| Model | What it needs | Where what it reads goes |
|---|---|---|
| **An integrated one** (downloaded or imported) | llama.cpp and a GGUF model: *Download a model…*, or both downloaded and imported ([MODELS.md](MODELS.md)). It leaves the memory after 10 minutes without a question, and the next question takes some 15 seconds more | stays on your computer |
| **Ollama** | Ollama running, and a model pulled (`ollama pull qwen3:1.7b`); on a computer without a graphics card, qwen3:1.7b answers in a minute or two, a larger model in several: JTests waits 3 minutes, up to 7 when the page is long, and shortens the longest pages. A model JTests had loaded leaves the memory when you choose another and when JTests closes | your computer |
| **An OpenAI-compatible server** (vLLM, llama.cpp, LM Studio…) | its address, a model, a key if it asks one | that server: your network, or the internet if its address is there |
| **Claude** | an API key (typed, or `ANTHROPIC_API_KEY`) | Anthropic |

Ollama and the integrated model are asked for their likeliest answer: the same request on the same page nearly always gets
the same one. It is steadier, not better: **read each step before you keep it**, all the more with a small model.

**Downloading a model**: *File ▸ Download a model…* (or *Download a model…* in *Language model*) says what it will
fetch — llama.cpp b10896 from its GitHub release, when it is not there yet, and Qwen3-1.7B from Qwen's Hugging Face
repository, with their sizes, licences and the disk they take —, then on *Download* fetches them, checks each against
the SHA-256 of the file JTests was tried with — a file changed since is refused —, and installs them with their
licences. It shows how far it is, and *Cancel* stops it.

**Importing a model**: *File ▸ Import a model…* (or *Import a model…* in *Language model*) takes a file of this computer by its path, typed or found
with *Browse…* — from the folder of the path typed, else from your downloads folder —; JTests reads it from the disk, never through the page:

- **llama.cpp's release archive**, first and once — build b10896, `llama-b10896-bin-ubuntu-x64.tar.gz` on Linux,
  `llama-b10896-bin-win-cpu-x64.zip` on Windows, from https://github.com/ggml-org/llama.cpp/releases/tag/b10896:
  checked whole against the SHA-256 its release publishes, then its server and the libraries it loads unpacked into
  `~/.jtests/llm/`, with the licences JTests carries for them;
- a **GGUF model** (`.gguf`), Qwen3-1.7B (`Qwen3-1.7B-Q8_0.gguf`, https://huggingface.co/Qwen/Qwen3-1.7B-GGUF) or
  another: checked to be one, copied into `~/.jtests/llm/models/`, and run on that llama.cpp. Use only a model whose
  licence allows your use: JTests does not check it;
- a **model pack**, which JTests 1.2 and 1.3 built: checked before anything is kept — made for this platform, each
  file against the SHA-256 its manifest gives —, then unpacked into `~/.jtests/llm/` with its licences.

The import shows how far it is, and *Cancel* stops it, nothing kept. The models imported are listed under *The
integrated model*, to *Use it* or *Delete*. [MODELS.md](MODELS.md) says more.

**A server over https, and its certificate**: JTests trusts the certificate authorities of the Java runtime it comes
with, not your system's nor your browser's. A server whose certificate signed itself, or was signed by your company's
own authority, is refused: listing its models says so, with **See its certificate…**. The dialog shows the certificate
the server shows — whom it is made for, the names it covers, who signed it, its dates, its SHA-256 fingerprint —, read
by a handshake alone: nothing is sent to the server, your key least of all. Check the fingerprint with whoever runs the
server, then **Trust this certificate**: JTests then accepts that very certificate from that server — its host and its
port —, even if it names another host or is out of date, and no other certificate, from no other server. Claude never
uses it. Under *Certificates*, in *Language model*, **Import a certificate…** takes a `.pem`, `.crt`, `.cer` or `.der`
file — one certificate or several —, shows what it holds, then trusts it as an **authority**: every server whose
certificate it signed is trusted, its host's name checked as usual; Claude trusts it too (a company proxy's). Each
certificate trusted is listed there, to *Delete*. They are kept in `~/.jtests/certificates/`, which an upgrade keeps.

## Your data

- **Each site's login** stays in JTests' memory while it runs: it is never written to disk, never logged, never put
  in a model's prompt or in a test (a test reads it from its environment). You give it again each time JTests
  starts. Wherever it appears in a page, a DOM or an error, it is replaced by `{{username}}` or `{{password}}` before
  anything leaves the browser JTests drives.
- **What the model is sent**: what you ask; the steps done; the page's title, address and accessibility tree, and the
  elements a step can act on; the part of the site's map that matters, with your notes. To name a site's pages: what
  its analysis kept of each (address, title, headings, buttons and fields, links). For a question asked in *Ask a
  question*: the question, the page open's address and accessibility tree, the site's map's pages the question names
  (with your notes), and passages of this guide. For a suite from a document: the document's text, part by part, the
site's login taken out of it — to a model not on this computer only once you let documents go to it. The table above says where it goes. A Claude API key stays in memory only (or is read from `ANTHROPIC_API_KEY`).
- **What JTests keeps**: the sites, their maps (`site.md`) and tests in its workspace (below; never a login); your choice of model —
  provider, address, model, never the key —, and whether documents may go to a model not on this computer, in your Java user preferences (`org/jtools/jtests/model`); its log in
  `~/.jtests/logs/`; the port and its other settings in `jtests.ini` beside the program and in the *Settings* menu;
  the ready-to-run suites you export and the demos' movies in `~/.jtests/exports/` (`exports/` beside the
  `--workspace` given), never a login; the models you import, with their licences, in `~/.jtests/llm/` (`llm/` beside the `--workspace` given); the FFmpeg you chose or downloaded for the movies in `~/.jtests/ffmpeg/`.
- **Nothing is installed** in the site you test, nor in the browser: JTests reads the DOM and does the steps through
  the browser's own debugging connection (Playwright). The only things it adds to a page are a step's highlight and,
  in a demo, a drawn pointer: overlays the clicks go through, the highlight removed before the page is read.
- **This computer only**: JTests answers `127.0.0.1` alone. `--host 0.0.0.0` would let anyone who can reach the port
  drive the browser with this session's logins and run tests on your computer: keep the default.
- **Your right to automate**: test only sites you are entitled to use this way — read their terms of use. Some
  forbid automated access.

## The workspace

The sites and their tests are kept in `~/.jtests/workspace` (`--workspace DIR` for another folder), shown in
*Sites*:

```
sites.json                       the sites: name, address — never a login
sites/<site>/java/<Name>.java    the tests and the suites: what is shown, and what runs (edit them by hand if you wish)
sites/<site>/tests/<Name>.json   a test's plan: its steps, each with its expected result, and its request
sites/<site>/site.md             the site's map, with your notes for the model — yours to read and to write in
sites/<site>/proposed.json       which of the tests proposed from the map were built, and what the site is for
sites/<site>/suites/<Name>.json  a suite: its title, its tests in order — its .java is written from it
sites/<site>/documents/<Name>.json  the tests proposed from a document: their requests, which you chose, which were built — never the document
sites/<site>/runs/<id>.json      each run: its results, the end of its output — scrubbed of the login
sites/<site>/runs/<id>/          what a run's failed tests left: a screenshot per failed step, <Test>-trace.zip and
                                 <Test>-browser.log, scrubbed of the login (raw/ holds them, as written, until the run ends)
```

### Running the saved tests elsewhere

A saved test is a plain JUnit 5 class for Playwright for Java: it runs in your own build too, with JUnit 5 and
`com.microsoft.playwright:playwright` on the classpath. Its environment:

| Variable | What |
|---|---|
| `JTESTS_SITE_URL=https://test.example.com/` | the site's address: the test opens it, and goes to each of the site's pages at its path there (by default, the address it was made with) |
| `JTESTS_USERNAME`, `JTESTS_PASSWORD` | the site's login, for a test that logs in |
| `JTESTS_HEADLESS=false` | shows the browser (it runs without a window by default) |
| `JTESTS_SLOW_MO=500` | milliseconds between actions, to watch it |
| `JTESTS_BROWSER_CHANNEL=chrome` (or `msedge`) | this computer's Chrome or Edge, rather than Playwright's Chromium |

**In another environment** — the same site at another address, staging then test then production —, the tests go
where the site is. In JTests, that is the address *Sites* gives: change it, and Build, Demo and the runs follow it; a
test JTests wrote is written again for it before its next run (one written or edited by hand, or saved without its plan,
is left as it is, with the address in its code).
To move a workspace, copy its folder (or point `--workspace` at it), set the site's address in *Sites*, and give the
site's login for the session; the site's map serves again once the site is analysed at its new address. Outside
JTests, set `JTESTS_SITE_URL`.

### Export and import

**File ▸ Export tests…** opens the export: the site's suites and tests, those chosen in the view you are on ticked
— the tests checked in **Tests**, the test or suite shown —, and the format. **Export…** in **Tests**, a test's page and
**Suites** opens it too. A suite's tests go with it:

| Format | What it holds | For |
|---|---|---|
| **JTests file** (`<site>-tests.jtests.json`) | readable JSON: the site's name and address (never its login); each test JTests wrote and nobody edited as its plan, any other (written or edited by hand, or saved without its plan) as its Java; the suites | another JTests: another computer, another site, another environment |
| **Maven project** (`<site>-tests-maven.zip`) | `pom.xml`, the tests' and suites' Java in `src/test/java`, a README | IntelliJ IDEA, Eclipse, `mvn test`, a build server |
| **Gradle project** (`<site>-tests-gradle.zip`) | `settings.gradle.kts`, `build.gradle.kts`, the same sources and README; no Gradle wrapper (IntelliJ IDEA and Eclipse bring their own Gradle) | the same, with Gradle |
| **Playwright Test project (TypeScript)** (`<site>-tests-playwright.zip`) | `package.json`, `playwright.config.ts` (a project per suite, one for the tests no suite holds), each test as `tests/<Name>.spec.ts` written from its plan, a README | `npx playwright test`, in Node.js 20 or later |
| **Ready-to-run suite (this computer's platform)** (`<site>-<suite, test or tests>-linux.tar.gz`, `-windows.zip`) | the tests and suites compiled, with what runs them: a Java runtime, Node.js, JTests' runner (with Playwright for Java and JUnit), their licences, `run-tests.sh` or `run-tests.bat`, a README | a computer, or a CI job, with nothing installed but Chrome or Edge |

A project names JUnit and Playwright for Java at the versions JTests compiles the tests with, and holds neither a
library (Maven or Gradle downloads them, and Playwright its browsers) nor a login: its README lists the environment
the tests read. Its tests JTests wrote are written first for the site's address as *Sites* gives it, as before a run.

**A Playwright Test project** holds the tests in TypeScript, for Playwright Test (`@playwright/test`, at the minor
version of the Playwright JTests drives): each test JTests wrote from its plan is written again as a spec, step for step — one
test per step, run in order, a step that does not pass skipping those after it and leaving a screenshot in the report.
It reads the same environment as the Java tests, but for `JTESTS_REPORT_DIR`: its screenshots go to Playwright's
report (`npx playwright show-report`). A test with no plan that says what it does — Java written or edited by
hand — cannot be written in TypeScript: JTests refuses the export and names it; leave it out, or export a Maven or
Gradle project. `npm install`, then `npx playwright test` runs each test once, `npx playwright test --project=<suite>` a
suite; a suite's tests run in their files' alphabetical order, not the suite's.

**A ready-to-run suite** needs no Java, Maven nor IDE: unpack it and run `./run-tests.sh` (Linux) or `run-tests.bat`
(Windows). It prints each step's result as it ends (`✓ 3. Open the orders`, `✗ 5. Save the order — why`), the
totals, writes `reports/report.md` beside the screenshots of the failed steps, and exits 0 when every test passed, 1
otherwise — what a CI job needs. `JTESTS_SITE_URL` points it at another environment, `JTESTS_USERNAME` and
`JTESTS_PASSWORD` give the login (it holds none), `JTESTS_HEADLESS=false` shows the browser; it drives the Chrome
installed, else Edge, or the one `JTESTS_BROWSER_CHANNEL` names. It carries this JTests' own runtime and Node.js, so
it is made for the platform JTests runs on — Linux x64 or Windows x64 —, and weighs about as much as a distribution,
150 MB (200 MB from a source build, whose runtime is the whole JDK). Writing it takes up to a minute: JTests
writes it into `~/.jtests/exports/`, beside the workspace, says where, and the browser downloads it. From a source
build, the licences it carries are those the build collects (`app/target/dist/licences`); JTests refuses to make one
when a part or its licence is missing.

**File ▸ Import tests…** (or **Import tests…** in **Tests**) brings a JTests file into the site chosen in the bar. A preview first: each test, new or
already on the site; each suite; the tests that are Java written by hand. Then your choices: replace what the site has
under the same names, or keep it; and Java written by hand is imported only if you tick that you trust where the file
comes from — it runs on this computer when its test runs. A test's plan is checked as a model's answer is, moved onto
the site's address, and JTests writes its Java; a suite is written from its list, and left out when it holds a test
neither in the file nor on the site. A file JTests cannot read is refused whole, nothing imported.

**To move tests to another environment**: export a JTests file, add the site at its other address in *Sites* (in
this JTests or another), and import the file into it: the tests go to the new address.

## Command-line options

`./jtests.sh --help` (or `jtests.bat --help`) lists them all:

| Option | What |
|---|---|
| `--workspace DIR` | the folder of the sites and their tests (default `~/.jtests/workspace`) |
| `--browser chrome\|msedge` | the browser Build, demos and tests run in (default: Chrome if installed, else Edge) |
| `--headless` | never opens a browser window, not even for a demo or a login by hand |
| `--port N` | the port of JTests' page (default 8096, or `jtests.ini`'s) |
| `--no-browser` | starts without opening JTests' page; it then runs until stopped |
| `--keep-alive` | keeps running once the last page is closed |
| `--log-level LEVEL`, `--verbose`, `--log-file FILE` | the log |
| `--lang en\|fr` | the language of JTests' console and log (the page's: *Settings ▸ Language*) |
| `--host H` | the address it answers on — see [Your data](#your-data) before changing it |

### Tests, demos and movies from the terminal

Three commands do what Tests' Run button, Build's Demo and its movie do, without the page. They work on the tests
JTests keeps in the workspace, and end with an exit status a script can read: 0 passed or done, 1 a test failed or
the demo stopped at a step, 2 a wrong command line, 3 it could not run.

```
./jtests.sh run SITE TEST|SUITE... [--watch]
./jtests.sh demo SITE TEST [--pause SECONDS]
./jtests.sh movie SITE TEST [--format gif|mp4|webm] [--out FILE] [--pause SECONDS] [--headless]
```

- **`run`** runs saved tests, or one suite, of a site, each test's result listed, then the run's report folder.
  `--watch` shows the browser and slows it down, as Tests' Watch does.
- **`demo`** plays a test's demo in a browser window, a pause before each step (2 seconds by default).
- **`movie`** films a test's demo and writes the movie into the exports folder: a GIF by default; MP4 and WebM need
  FFmpeg, as in Demos (*+ New demo*). `--out` copies it to a file or a folder. With `--headless`, no window opens.

`SITE` is a site's name or id, as the Sites view shows it, and `TEST` a test's name. `--workspace` and `--browser`
work as above. When a test logs in, the site's login is read from `JTESTS_USERNAME` and `JTESTS_PASSWORD`, as a
ready-to-run suite reads it; without them, it is asked in the terminal, the password unseen. It is never kept.
On Windows, use `jtests.bat`: `JTests.exe` has no console. `./jtests.sh run --help` shows the commands.

## How it works

```
 JTests' page               the program (Java)                              the browser it drives (Chrome, Edge)
 ┌──────────────────┐ HTTP ┌───────────────────────────────────────────┐ Playwright ┌─────────────────────┐
 │ site · login ·   │────▶ │ api ─▶ core: the chat (BuildSession)      │──────────▶ │ the site under test │
 │ chat · tests ·   │ JSON │              the workbench: sites, tests, │            └─────────────────────┘
 │ suites · runs ·  │      │              suites, runs (Workspace)     │
 │ model            │      │ model: integrated (llama.cpp) · Ollama ·  │  a JVM of its own per run:
 └──────────────────┘      │        a server · Claude                  │   the tests, on the JUnit Platform
                           │ runner: javac, then JUnit ────────────────────▶
                           └───────────────────────────────────────────┘
```

1. **Log in**: JTests finds the login form — a password field, the login field of its form, on one page or two, and
   the button that sends them. Single sign-on, a second factor or a captcha it cannot pass: you log in by hand in
   the window, then press *I am logged in*.
2. **One step at a time**: the page is read as its accessibility tree (Playwright's ARIA snapshot). The model answers
   with one step as JSON, from a **closed set**: click, fill, select, tick, untick, press, hover, navigate, and the
   checks expect_visible and expect_text — or done. JTests checks it: an action of the set, an element the page has
   exactly once, a URL of the site's own origin. A refused answer is asked again with the reason, three times at
   most. The step is done out of sight, its expected result asked for and checked there, and the test saved. When a
   step that types, chooses or ticks brings nothing else to the page, or the model finds no check of it that holds,
   JTests writes one itself: the field holds the value, the option is chosen, the box is ticked. Never for the login or a password.
3. **The test** is written by JTests from the steps done, never by the model: a JUnit 5 class with a fresh browser
   context, the login as the guide did it (then checked gone), the steps, and the checks as Playwright assertions. It
   is compiled when saved, and refused if it does not compile.
4. **A run** compiles the tests (or the suite) with JTests' own javac and runs them in a JVM of their own on the JUnit
   Platform, the site's address and login in its environment; each result comes back as it ends. One run at a time; a run stopped
   is killed with its browser.
