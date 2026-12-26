# JTests — user manual

What to do in JTests, task by task, from installing it to running its tests in your build. Each task says where to
click and what to expect. [The user guide](USER-GUIDE.md) is the reference: every view, every option, everything
JTests keeps or sends.

1. [Install and start JTests](#1-install-and-start-jtests)
2. [Give JTests a language model](#2-give-jtests-a-language-model)
3. [Add the site you test](#3-add-the-site-you-test)
4. [Let JTests learn the site](#4-let-jtests-learn-the-site)
5. [Build a test in the chat](#5-build-a-test-in-the-chat)
6. [Change a test](#6-change-a-test)
7. [Show JTests what to do](#7-show-jtests-what-to-do)
8. [Ask a question](#8-ask-a-question)
9. [Play a test as a demo](#9-play-a-test-as-a-demo)
10. [Film a demo](#10-film-a-demo)
11. [Run tests and read the results](#11-run-tests-and-read-the-results)
12. [Group tests into a suite](#12-group-tests-into-a-suite)
13. [Make tests from a document](#13-make-tests-from-a-document)
14. [Try other ways through a test: the monkey test](#14-try-other-ways-through-a-test-the-monkey-test)
15. [Export tests, import them, run them elsewhere](#15-export-tests-import-them-run-them-elsewhere)
16. [Run tests from a terminal or a CI job](#16-run-tests-from-a-terminal-or-a-ci-job)
17. [Keep your data to yourself](#17-keep-your-data-to-yourself)
18. [When something goes wrong](#18-when-something-goes-wrong)

## 1. Install and start JTests

1. Download the archive for your platform, Linux x64 or Windows x64, from the
   [Releases page](https://github.com/j4ckk0/JTests/releases), and unpack it anywhere.
2. Make sure **Google Chrome or Microsoft Edge** is installed: JTests drives it. It needs nothing else, since it
   carries its own Java runtime.
3. Start `./jtests.sh` on Linux, or `JTests.exe` on Windows. Your browser opens JTests at `http://127.0.0.1:8096/`.

JTests runs on your computer only, and answers no other. It stops 15 seconds after you close its last page. To
quit at once, use *File ▸ Quit*.

The page speaks English or French: your browser's language, or the one you choose in *Settings ▸ Language*.
*Help ▸ User manual…* opens this manual.

## 2. Give JTests a language model

The model finds, on the page, the element each step of yours acts on. JTests comes without one, so choose one once.
JTests keeps your choice.

**The simplest: Ollama, free, nothing leaving your computer.**
1. Install Ollama from https://ollama.com/download. Once installed, it runs in the background.
2. In a terminal (on Windows, PowerShell), type `ollama pull qwen3:1.7b`. It downloads the model, 1.4 GB, once.
3. In JTests, open **Language model**. As *Provider*, choose *Ollama, on this computer*, click `qwen3:1.7b` in the
   list, then **Use this model**.

**Without Ollama:** *File ▸ Download a model…* fetches llama.cpp and Qwen3-1.7B from their authors, then JTests runs
them itself.

**A server of your own over https:** choose *A server*, type its address (`https://…`), and list its models. If its
certificate signed itself, or your company signed it, JTests says it does not trust it: click **See its
certificate…**, check its fingerprint with whoever runs the server, then **Trust this certificate**. Your company's
authority can be imported once instead: *Certificates* ▸ **Import a certificate…** ([user guide](USER-GUIDE.md#choosing-a-language-model)).

**Claude, online:** choose *Claude (Anthropic)* and give an API key from your Anthropic account. Claude guides much
better and faster. What JTests reads of the site is then sent to Anthropic.

The bar at the top shows the model in use (*Model: qwen3:1.7b*). Without a graphics card, a small model takes from a
few seconds to a minute or two for each step, and misses an element now and then.
[Language models](MODELS.md) says which model suits your computer.

## 3. Add the site you test

1. Open **Sites**, then **+ New site**. Give it a name (*My shop*) and its address (`https://shop.example.com/`), then
   **Create site**.
2. If the site has a login, click **No login** in the bar at the top, type the login and its password, and click
   **Use for this session**.

JTests keeps the login **in memory only**: never on disk, in a test or in what the model reads. Give it again each
time you start JTests. A test that logs in never holds the login: in JTests, it uses the one given for the session;
elsewhere, it reads `JTESTS_USERNAME` and `JTESTS_PASSWORD`.

A site whose login JTests cannot fill (single sign-on, a second factor, a captcha) is logged into by hand. JTests
opens a browser window, you log in there, then click **I am logged in**.

To test another site later, choose it in the *Site* list of the bar, or use **Use this site** in *Sites*.

## 4. Let JTests learn the site

Do this once per site, before your first test. It makes the model find pages far better.

1. Open **Build**. Under *1. The web site*, click **Analyse the site**, or **Log in and analyse** when the site asks
   for a login.
2. JTests follows the site's links out of sight, opens its menus and tabs, and maps its pages and their forms. The
   model then names what each page is for. The count of pages found grows as it goes, and **Stop** ends the analysis
   early.
3. When it is done, *Its map: 24 pages* appears. **See it** shows the pages. In *Notes*, you can tell the model what
   the map cannot say, such as "the Orders page lists only the last 30 days". Then click **Save the notes**.

JTests never clicks *Log out*, nor anything that deletes, while it maps the site. The pages your tests reach behind a
button, such as a checkout's, are added to the map as you build.

**Tests to start with.** Once the site is analysed, its page in **Sites** has **Proposed tests**: the tests JTests can
make from the map alone. Tick the ones you want and click **Build the chosen tests**; JTests tries each on the site and
keeps those that work, in a suite. The ones marked **leaves something on the site** create it, at each run: use a test
site.

## 5. Build a test in the chat

![Build: the site and its map, the test, the chat that built it, and its actions](images/build.png)

1. In **Build**, under *2. The test*, type a name in *or a new one:*: a capital letter first, then letters and
   digits, such as `AddTheBackpack`. Click **Create**.
2. Under *3. The chat*, say what the test should do, one step per line, and click **Send** (or press Enter):

   ```
   log in
   add the backpack to the cart
   open the cart
   check the cart shows 1 item
   ```

3. JTests works out of sight and says what it does. Step 1 opens the site and step 2 logs in. For each of your lines,
   the model finds the element on the live page, JTests does the step, and checks its expected result there. The
   steps appear under *4. The actions*.
4. Read what the chat says. When the model acts on an element with none of your words, the step is added and the chat
   warns you: *Step 4 acts on button "Save", which has none of your words: if it is not what you meant, say undo.*
   Messages you sent meanwhile wait for your answer: say **undo** to take the step back, or **yes** to go on.

**A check you ask for is what the site should do.** *Check that the total is 12 €* is kept as you say it, even when
the site does not do it now, because of a defect or a feature not yet there. The step is marked *fails on the site*,
and a run of the test fails there until the site does it.

**Stop** ends JTests' work on your message. The test is saved as each step is kept, as a JUnit class with its plan.

## 6. Change a test

In the chat, in your own words, in English or French:

| To | Say, for example |
|---|---|
| Remove steps | *remove step 3*, *remove steps 5 to 8*, *remove the last two steps* |
| Move a step | *move step 4 before step 2* |
| Change a step | *change step 3: click the blue button* |
| Add a step somewhere | *after step 2: open the cart* |
| Add or change a check | *step 4 should check: the cart shows 1* |
| Take back the last change | *undo*, then *redo* |
| See the steps | *show the steps* |

Or use a step's buttons under *4. The actions*: select it, then **Edit** (what it says it does), **Move it up** and
**Move it down**, **Change…**, or **Delete it**.

In **Tests**, the test chosen shows *The plan*: reorder steps, change what each says it does, delete a step or drop
an expected result, then **Save the plan**.

A test whose Java file you edited by hand is run as you wrote it. Its plan no longer describes it, so Build and Demo
leave it alone.

## 7. Show JTests what to do

When words do not work, or no model is chosen, show the steps instead:

1. In **Build**, click **Let me show you**, beside *Send*. A browser window opens where the test's last step leaves
   the site: logged in, every step played.
2. Do the steps yourself: click, fill a field, choose in a list, tick a box. Each becomes the test's next step, saved
   at once. **Alt+click** a text to check that it is shown.
3. Click **Done**. JTests plays the test again out of sight, as it will run, to see that your steps work there too.

Passwords, one-time codes and card numbers are never recorded: the test logs in with the site's login.

## 8. Ask a question

Above the message box, choose **Ask a question** instead of *Build the test*, then ask: *where do I change my
address?*, *what does the Orders page show?*. JTests answers from the page open, the site's map and this
documentation. It adds no step. An answer about what the site shows may come with **Make it a check**, which adds
that check to the test. A change asked here, such as *remove step 3*, is offered back with **Do it in Build the
test**.

## 9. Play a test as a demo

**Demo**, under *4. The actions*, plays the test in a browser window. Each step is pointed at and explained before it
is done, like a living user guide.

- **Pause**, then **Next**, goes one step at a time. **Play all** goes on.
- *Pause before each action* sets the pace.
- A demo stops at a check that does not hold, as a run does.

When *Demo* is greyed, its tooltip says why. JTests may still be working on a message or a showing, or there may be
no test chosen or no step yet.

## 10. Film a demo

1. Open **Demos**, then **+ New demo**.
2. Choose the *Test*, a *Format*, and the pause before each action. GIF needs nothing. MP4 and WebM need FFmpeg: the
   panel *FFmpeg: for MP4, WebM, and converting* finds yours, or **Download FFmpeg** fetches one.
3. Click **Play and film**. The demo plays in a browser window and is filmed. **Stop** ends it there and keeps what
   was filmed.

The movie is written into the exports folder, and Demos lists it. Play it in the page, **Download** it, **Convert**
it to another format, or **Delete** it. An MP4 written by the FFmpeg JTests downloads plays in VLC, not in web
browsers: convert it to WebM for a web page.

## 11. Run tests and read the results

- **One test, in Build:** **Test**, beside *Demo*, runs it and shows each step's result, then *The report*.
- **Several tests:** in **Tests**, tick them and click **Run 3**. Tick *watch* to see the browser, slowed down.
- **A suite:** in **Suites**, choose it and click **Run**.

**Runs** shows each run, newest first. The run chosen fills in live: each step's result as it ends. Under a step that
failed, JTests says why:
- **what it expected and what happened**, what the browser was waiting for, and **the page then**: its title and
  address;
- **a screenshot** of the page;
- **Show the trace**: Playwright's Trace Viewer opens in a tab, on the steps after the login up to this one. Click an
  action to see the page before and after it, its console and its network. **Download the trace** keeps the file. A
  failure while opening the site or logging in has no trace: those steps are never recorded;
- **what the browser told**: console errors and warnings, page errors, requests that failed or were refused, each
  with the step it came in;
- **the Java stack trace**.

The login is scrubbed from all of it. The trace and the screenshot keep what the site showed: look at them before you
share them. **Bug report** ▸ **Write it** writes the failure as a Markdown report, ready to paste into an issue
tracker. **Stop** ends a run under way, its browser with it.

To clear old runs, tick them in the list (the box above the list ticks them all) and click **Delete**, or click
**Delete** on a run's page. Their screenshots and traces go with them. Suites, Sites, Demos and the integrated models are cleared the same way; a site
that still has tests or suites is kept, and says so.

A step after a failed one is *not run*. A check marked *fails on the site* fails each run until the site does it.

![A run beside the list of runs: each step's result; for a step that failed, why, and the page when it failed](images/run.png)

## 12. Group tests into a suite

1. Open **Suites**, then **+ New suite**.
2. Give it a *Name*, which is a Java class such as `Smoke`, and a *Title*, such as "The smoke tests".
3. Click **add** beside each of the site's tests to include, and put them in order with **Up** and **Down**.
4. Click **Create suite**.

Or, in **Tests**, tick the tests and click **Make a suite of them**. A suite runs its tests in its order, as one JUnit
suite.

![The suites: the list, and beside it the suite chosen, its tests picked and ordered](images/suites.png)

## 13. Make tests from a document

Give JTests the site's user manual or a specification. The model proposes the tests a tester would make of it.

1. **Analyse the site first** (task 4): the model reads the site's map with the document, and names the pages, links,
   buttons and fields as the site does.
2. In **Documents** (in the menu, after Suites), click **+ Add a document**, then **Choose a document…**. Your
   documents stay in the list on the left, to come back to: click one to see its proposals on the right. It takes a Word (.docx), LibreOffice Writer (.odt), PDF, text, Markdown or HTML file. Save
   an older Word file (.doc) as .docx first; for a scanned PDF, make its text readable first (OCR).
3. The model reads it part by part. *Part 3 of 16* shows how far it is, and **Stop** keeps what was proposed until
   then. Once read, the document is shown, and says how many of its parts were not read.
4. **1. Tick the tests you want**. Each proposal is a test's actions in order, under the heading it came from: *Click
   Add to cart on the Backpack; click the cart; click Checkout and check that "Checkout: Your Information" is shown*.
   Each test starts on the site's first page after the login, which JTests does itself: there is no test of the
   login among them (a wrong password, for instance).
   A model often leaves out the actions that lead to what a test checks (*Click Remove* with nothing in the cart).
   Click **Edit** on the proposal: add the missing actions, one per line, and save. Or choose in **Starts after** a
   saved test that gets there (*AddToCart*): Build plays its steps first, then adds the proposal's. A small model (under
   7B, such as qwen3:1.7b) leaves out the most, and the page says so: qwen2.5:7b in Ollama, or Claude, does better.
5. **2. Build them**: click **Build the 4 chosen tests**. Build opens on the first one and makes it at once, a step for
   each action. Above the message box, it says *Test 1 of the 4 chosen from Bank manual.md*. Give the site's login
   first when it asks for one: Build waits for it.
6. When Build is done, check the test's steps (change them in the chat if you like), then click **Build the next
   test**. After the last one, Build says *Every test chosen is built* and links to the suite. A test Build could not
   make is offered again at the end: **Build the ones left**.
7. Each test you build goes in the document's suite, named after the file: *BankManual*, titled *From Bank manual.md*.
   **Back to the document** returns to the document in Documents, to tick more.

![Documents: the documents read in a list, and beside it the one chosen, its tests proposed each as its actions in order under the heading it came from](images/documents.png)

On a local model without a graphics card, each part takes a few minutes: a long manual takes the better part of an
hour. Stop when you have enough; the proposals are kept until you click **Forget the proposals** (on the document, or
on the documents checked in the list). The document itself is never
kept, nor logged. A small model proposes fewer tests, and sometimes a step alone, the same test twice, or a check of
what a page lists rather than of what the document says; what you tick is what gets built. A larger model proposes
better.

If the site's login was given this session, it is taken out of the document before the model reads it. If the
document prints a test account, give the login first. A model that is not on this computer (Claude, or a server at
another address) would be sent the document's text, so JTests asks once first: **Let documents be sent to it**, or
**Choose a model on this computer**.

## 14. Try other ways through a test: the monkey test

Once a test passes, the monkey test plays variants of it that use the site in ways the test does not:
- **limit values**: in each field the test types in, what the field accepts at its edges and past them: empty, too
  short or too long, its bounds and one step past, a wrong format, the list's other choices. Never the login, a
  password or a card's details.
- **other routes**: a link's page opened by its address, a form sent with Enter instead of its button. The site
  should take these the same way as the test.
- **random clicks**: from pages the test reaches, clicks on the site's links and buttons until a page breaks. Never
  *Log out*, nor anything named like *Delete*, *Cancel* or *Close the account*, nor a link showing the login.

To play them:
1. In **Tests**, choose the test. Under **Monkey test**, click **Allow sending this site's forms, then play the monkey test**. Variants
   type and send what the test does not, so JTests asks this once for each site. Test on a site you may change,
   never production.
2. JTests plays the test itself first, out of sight, reading its fields' limits. Then it plays each variant: *Variant
   7 of 22*. **Stop** keeps those played.
3. Each variant says how the site took it: *Same reaction as with the test*, *Not the test's page at step 5*, *Works this way
   too*, *Does not work this way, at step 2*, *Broke the site at step 3*. Under it come what the site showed there:
   a field refused, a message, an error status, and errors the test itself never meets (*Error not in the test: GET
   /api/receipt → 500*).
4. **Keep as a test** makes a variant a test of its own, in the suite *BankRentVariants*. Where the site took a value
   otherwise, first choose the check that the new test verifies among those that held there.

![The monkey test of a transfer: each value tried, how the site took it, and the checks to keep](images/monkey-test.png)

## 15. Export tests, import them, run them elsewhere

*File ▸ Export tests…*, or **Export…** in Tests and Suites. Choose the tests or suites, then the format:

| As | To |
|---|---|
| *JTests file* | import into another JTests, on another computer or for another environment. Readable JSON, never a login |
| *Maven project*, *Gradle project* | open in IntelliJ IDEA or Eclipse, or run with `mvn test` or `gradle test` |
| *Playwright Test project (TypeScript)* | run with `npx playwright test` |
| *Ready-to-run suite* | run where nothing is installed but Chrome or Edge, in a CI job: it exits 0 or 1 |

*File ▸ Import tests…* reads a JTests file. For each test and suite in it, choose **add**, **replace** or **leave
out**, then **Import**.

**Another environment of the same site** (staging, test, production): in JTests, change the site's address in
*Sites*, and the tests follow it. Outside JTests, set `JTESTS_SITE_URL` to the other address. A test that logs in
reads `JTESTS_USERNAME` and `JTESTS_PASSWORD`.

## 16. Run tests from a terminal or a CI job

Without the page, on the tests JTests keeps:

```
./jtests.sh run SITE TEST|SUITE... [--watch]
./jtests.sh demo SITE TEST [--pause SECONDS]
./jtests.sh movie SITE TEST [--format gif|mp4|webm] [--out FILE]
```

Each ends with a status a script can read: 0 passed, 1 a test failed, 2 a wrong command line, 3 it could not run. On
Windows, use `jtests.bat`. A test that logs in reads `JTESTS_USERNAME` and `JTESTS_PASSWORD`, or asks in the terminal.

In a CI job with nothing installed, use a ready-to-run suite (task 15). Its README gives the command line.

## 17. Keep your data to yourself

- **A site's login** stays in JTests' memory only. It is never written, logged, put in a test, or sent to a model.
- **The model** is sent what you ask and what the page shows, never a password. With Ollama or the integrated model,
  nothing leaves your computer. With Claude, or a server at another address, it does, and JTests asks before it sends
  a document.
- **Your tests**, the sites' maps, the runs and the proposals from documents are files in `~/.jtests/workspace`. Read
  them, version them, or edit them as you like.
- **Test only sites you are entitled to automate.** A test that changes data changes it wherever it runs,
  production included.

All of it in detail: [Your data](USER-GUIDE.md#your-data), in the user guide.

## 18. When something goes wrong

| What you see | What to do |
|---|---|
| Each step takes a minute or more | The model runs on your processor. Choose a smaller model, or Claude ([language models](MODELS.md)). |
| A step acts on the wrong element | Say *undo*, then say the step again with the words the page shows: its button's text, its field's label. Or [show it](#7-show-jtests-what-to-do). |
| *No language model is chosen* | Choose one (task 2). Without one, *Let me show you*, *undo* and the chat's own commands still work. |
| The login form is not filled | Check the login given in the bar. A site that needs a second factor is logged into by hand: **I am logged in**. |
| The analysis stops at the login page | Give the login, then **Give it and analyse again**. |
| *Demo* is greyed | Its tooltip says why: JTests is working, a showing is under way, or there is no step yet. |
| A run fails at a check marked *fails on the site* | The site does not do what the check asks. It may be a defect, or the check may be wrong: change it in Build. |
| An MP4 does not play in the page | Download it and play it in VLC, or **Convert** it to WebM. |
| *… shows a certificate this computer does not trust* | The model's server has a certificate of its own: **See its certificate…**, check its fingerprint with whoever runs the server, then trust it (task 2). |
| The page says the server stopped | JTests stops 15 seconds after its last page closes. Start it again. |
| Port 8096 is taken | Start it with `--port 8097`. |

*Logs ▸ Open the log* opens JTests' log, kept in `~/.jtests/logs/`. It never holds a login, nor what the model was
sent or answered.
