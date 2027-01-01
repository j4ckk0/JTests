package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 - 2027 jtools.org
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The chat through {@link JTests}, on a workspace of the test's own: its test saved at every step, the Tests view's
 * edits and deletes followed — neither undoes the other —; messages enqueued, kept for the login, played and stopped;
 * the site map given to the model.
 */
class ChatAndLibraryTest {

    /** Compiles everything, runs nothing. */
    private static final TestExecutor COMPILER = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    private static final LanguageModel CLICK_ORDERS = new LanguageModel() {
        @Override
        public String answer(ModelRequest request) {
            return "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}";
        }

        @Override
        public String describe() { return "fake"; }
    };

    @Test
    void savesEveryStepAndFollowsTheTestsViewsEditsAndDeletes(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");

        jtests.createTest(site.id(), "OpenOrders");
        assertTrue(workbench.library().tests(site.id()).isEmpty(), "nothing kept before the first step");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        assertEquals(1, workbench.library().plan(site.id(), "OpenOrders").steps().size(), "the first step saved as it is added");
        jtests.chat("Open them again");
        awaitEnd(jtests);
        assertEquals(2, workbench.library().plan(site.id(), "OpenOrders").steps().size(), "each step saved as it is added");

        // the test's page edits it: the chat shows it so, and its next step goes on from it
        jtests.editTest(site.id(), "OpenOrders", List.of(new PlanEdit(1, "Open them again", false)));
        assertEquals(List.of("Open them again"), captions(jtests.state()));
        jtests.chat("Then open them once more");
        awaitEnd(jtests);
        assertEquals(List.of("Open them again", "Open the orders"),
                workbench.library().plan(site.id(), "OpenOrders").steps().stream().map(step -> step.action().caption()).toList());

        // another site: none there; back: the same test, with its steps
        Site other = workbench.sites().save("", "Other", "https://other.example/");
        assertEquals("", jtests.switchSite(other.id()).testName());
        assertEquals("OpenOrders", jtests.switchSite(site.id()).testName(), "each site its own test");
        assertEquals(2, jtests.state().steps().size());
        // the program run again on the same workspace: no test chosen, on any site
        JTests again = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        assertEquals("", again.state().testName(), "a restart opens no test");
        assertEquals("", again.switchSite(site.id()).testName());

        // the Tests view deletes it: the chat works on none, and nothing writes it again
        jtests.deleteTest(site.id(), "OpenOrders");
        assertEquals("", jtests.state().testName());
        assertTrue(workbench.library().tests(site.id()).isEmpty());
    }

    @Test
    void buildsWhatTheChatAsksAloneAndSaysWhatItDoes(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        assertEquals("“orderTea” is not a name JTests can use: a capital letter, then letters and digits (OrderTea, LoginSmoke2).",
                jtests.nameRefusal(site.id(), "orderTea").english());
        assertEquals("« orderTea » n’est pas un nom que JTests peut prendre : une majuscule, puis des lettres et des chiffres (CommanderDuThe, Connexion2).",
                jtests.nameRefusal(site.id(), "orderTea").in(Locale.FRENCH), "said in the page's language");

        jtests.createTest(site.id(), "OpenOrders");
        assertTrue(workbench.library().tests(site.id()).isEmpty(), "nothing kept, nor the site opened, before the chat says what it does");
        BuildState asked = jtests.chat("Open the orders");
        assertTrue(asked.working());
        BuildState enqueued = jtests.chat("rename step 2: Open the list of orders");
        assertTrue(enqueued.chat().stream().anyMatch(line -> line.text().equals("Enqueued: rename step 2: Open the list of orders")),
                "said while JTests works: enqueued");
        BuildState done = awaitEnd(jtests);
        for (int i = 0; i < 100 && done.chat().stream().noneMatch(line -> line.text().startsWith("Step 2 now reads")); i++) {
            Thread.sleep(20);
            done = jtests.state();
        }
        assertEquals("Open the list of orders", done.steps().getFirst().action().caption(), "then taken, once JTests had finished");
        List<String> said = done.chat().stream().map(ChatEntry::text).toList();
        assertTrue(said.contains("Step 2 added: Open the orders (click text \"Orders\")"), String.valueOf(said));
        assertEquals(1, done.steps().size(), "one step for the one thing asked: the model's further actions are not added");
        assertEquals(1, workbench.library().plan(site.id(), "OpenOrders").steps().size(), "the step saved as it was added");

        assertEquals("Step 2 stays where it is.", jtests.chat("move step 2 after step 2").chat().getLast().text());
        BuildState removed = jtests.chat("remove step 2");
        assertEquals(List.of(), removed.steps(), "the last step may go too: the test still opens the site");
        assertTrue(removed.chat().getLast().text().startsWith("Step 2 removed"), removed.chat().getLast().text());
        assertEquals(List.of(), workbench.library().plan(site.id(), "OpenOrders").steps());
    }

    @Test
    void laughsAtJackoAndDoesNothingElse(@TempDir Path folder) throws Exception {
        JTests jtests = withTwoSteps(folder);
        BuildState before = jtests.state();
        for (String said : List.of("Jacko a dit", "  jacko A DIT !", "Jacko a dit : supprime l’étape 3")) {
            int lines = jtests.state().chat().size();
            BuildState laughed = jtests.chat(said);
            assertEquals(List.of("USER " + said, "INFO Haha ! Super drôle !"), lines(laughed).subList(lines, laughed.chat().size()), said);
            assertEquals(before.steps(), laughed.steps(), "nothing done: " + said);
            assertEquals("Haha ! Super drôle !", laughed.chat().getLast().said().in(java.util.Locale.ENGLISH), "the same laugh on an English page");
            assertEquals(laughed.chat(), jtests.state().chat(), "kept in the state the page reads again");
        }
    }

    @Test
    void answersSmallTalkAndAddsNothing(@TempDir Path folder) throws Exception {
        JTests jtests = withTwoSteps(folder);
        BuildState before = jtests.state();
        for (String said : List.of("hello", "Merci !", "what can you do?")) {
            int lines = jtests.state().chat().size();
            BuildState answered = jtests.chat(said);
            assertFalse(answered.working(), "no model asked: " + said);
            assertEquals(2, answered.chat().size() - lines, said);
            assertEquals("USER " + said, lines(answered).get(lines), said);
            assertEquals(before.steps(), answered.steps(), "nothing added: " + said);
        }
        assertEquals(Said.of("chat.welcome").english(), jtests.state().chat().get(jtests.state().chat().size() - 3).said().english());
        assertEquals(Said.of("chat.whatIDo").english(), jtests.state().chat().getLast().said().english());

        // before a test is chosen, and while the builder works: answered at once
        Workbench workbench = new Workbench(new Workspace(folder.resolve("none")), COMPILER, Map::of);
        JTests none = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        assertEquals(List.of("USER bonjour", "INFO " + Said.of("chat.hello").english()), lines(none.chat("bonjour")));
        assertTrue(jtests.chat("Open them once more").working());
        BuildState busy = jtests.chat("thanks!");
        assertEquals("INFO " + Said.of("chat.welcome").english(), lines(busy).getLast());
        assertEquals(3, awaitEnd(jtests).steps().size(), "the step asked, nothing else");
    }

    @Test
    void answersAQuestionAboutAStepNamedByItsWords(@TempDir Path folder) throws Exception {
        JTests jtests = withTwoSteps(folder);
        jtests.chat("rename step 3: Check the invoices");
        BuildState before = jtests.state();
        String explained = lines(jtests.chat("what does step 3 do?")).getLast(), shown = lines(jtests.chat("show the steps")).getLast();
        for (String said : List.of("what does the invoices step do?", "ok so what does the invoices step check?", "please explain the invoices step")) {
            BuildState answered = jtests.chat(said);
            assertFalse(answered.working(), "no model asked: " + said);
            assertEquals(explained, lines(answered).getLast(), "the step its words name explained: " + said);
            assertEquals(before.steps(), answered.steps());
        }
        // both steps open the orders: the words name none alone, the list is shown
        assertEquals(shown, lines(jtests.chat("what does the orders step do?")).getLast());
    }

    @Test
    void makesWhatTheUserShowsStepsSavedAtOnceAndUndoneAsOne(@TempDir Path folder) throws Exception {
        java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<Browser.Shown>> listener = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser() {
            @Override
            public boolean hasWindow() { return true; }

            @Override
            public void startShowing(java.util.function.Consumer<Browser.Shown> shown) { listener.set(shown); }

            @Override
            public void stopShowing() { stopped.set(true); }

            @Override
            public int count(Target target) { return target.text().equals("More") ? 2 : 1; }
        };
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        assertEquals(1, awaitEnd(jtests).steps().size());

        jtests.chat("let me show you");
        BuildState showing = awaitEnd(jtests);
        assertTrue(showing.showing(), String.valueOf(lines(showing)));
        listener.get().accept(new Browser.Shown(Browser.Shown.Kind.CLICK, List.of(Target.role("link", "Invoices")), ""));
        listener.get().accept(new Browser.Shown(Browser.Shown.Kind.FILL, List.of(Target.of(Target.Kind.LABEL, "Search")), "Dune"));
        listener.get().accept(new Browser.Shown(Browser.Shown.Kind.SECRET, List.of(Target.of(Target.Kind.LABEL, "Password")), ""));
        listener.get().accept(new Browser.Shown(Browser.Shown.Kind.CLICK, List.of(Target.of(Target.Kind.TEXT, "More")), ""));
        listener.get().accept(new Browser.Shown(Browser.Shown.Kind.CHECK, List.of(Target.of(Target.Kind.TEXT, "3 invoices")), "3 invoices"));
        assertEquals(List.of("Open the orders", "Click “Invoices”", "Type “Dune” in “Search”", "Check “3 invoices” is shown"), captions(jtests.state()));
        assertEquals(4, workbench.library().plan(site.id(), "OpenOrders").steps().size(), "each step saved as it was shown");
        List<String> said = lines(jtests.state());
        assertTrue(said.contains("INFO " + Said.of("chat.showingNoPassword").english()), String.valueOf(said));
        assertTrue(said.stream().anyMatch(line -> line.startsWith("PROBLEM Not recorded: nothing tells that element apart")), String.valueOf(said));
        assertTrue(said.contains("DONE Step 3: Click “Invoices”."), String.valueOf(said));

        // the window is the user's: no other order meanwhile
        assertEquals("INFO " + Said.of("chat.showingSayDone").english(), lines(jtests.chat("remove step 2")).getLast());
        assertEquals(4, jtests.state().steps().size());

        jtests.chat("done");
        BuildState done = awaitEnd(jtests);
        assertFalse(done.showing());
        assertTrue(stopped.get(), "the page no longer records");
        assertTrue(lines(done).contains("DONE 3 steps shown."), String.valueOf(lines(done)));
        assertEquals("DONE " + Said.of("builder.testStillWorks").english(), lines(done).getLast(), "played again, as the test will run");
        assertEquals("INFO " + Said.of("chat.notShowing").english(), lines(jtests.chat("done")).getLast());

        jtests.chat("undo");
        assertEquals(List.of("Open the orders"), captions(awaitEnd(jtests)), "one undo takes the whole showing back");
    }

    /** A browser with a window, that tells what the user does there through {@link #act}. */
    static class ShowingBrowser extends BuildSessionTest.FakeBrowser {
        volatile java.util.function.Consumer<Browser.Shown> listener;
        /** Whether the page asks the user to log in by hand, until they did. */
        volatile boolean loginByHand;
        final java.util.concurrent.atomic.AtomicBoolean finished = new java.util.concurrent.atomic.AtomicBoolean();

        @Override
        public boolean hasWindow() { return true; }

        @Override
        public Login open(URI url, Credentials credentials) {
            Login login = super.open(url, credentials);
            return loginByHand ? new Login(false, List.of(), "Log in, please.") : login;
        }

        @Override
        public void startShowing(java.util.function.Consumer<Browser.Shown> shown) { listener = shown; }

        @Override
        public void finishShowing() { finished.set(true); }

        void act(Browser.Shown.Kind kind, Target target, String value) { listener.accept(new Browser.Shown(kind, List.of(target), value)); }
    }

    @Test
    void showsWhereTheAutomaticLoginAndTheStepsLeaveTheSiteInAWindow(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        ShowingBrowser browser = new ShowingBrowser();
        browser.loginForm = true;
        List<Boolean> launched = new java.util.concurrent.CopyOnWriteArrayList<>();
        JTests jtests = new JTests(visible -> {
            launched.add(visible);
            return browser;
        }, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.giveLogin(site.id(), "someone", "secret");
        jtests.chat("Open the orders");
        assertEquals(1, awaitEnd(jtests).steps().size());
        int played = browser.performed.size();

        jtests.chat("let me show you");
        BuildState showing = awaitEnd(jtests);
        assertTrue(showing.showing(), String.valueOf(lines(showing)));
        assertEquals(true, launched.getLast(), "opened anew in a window");
        assertTrue(browser.performed.size() > played, "the test's steps played there first");
        browser.act(Browser.Shown.Kind.CLICK, Target.role("link", "Invoices"), "");
        assertEquals(List.of("Open the orders", "Click “Invoices”"), captions(jtests.state()));
        assertTrue(lines(jtests.state()).contains("DONE Step 4: Click “Invoices”."), "after the login, step 2: " + lines(jtests.state()));
        assertThrows(JTestsException.class, () -> jtests.startDemo(java.time.Duration.ZERO), "a demo's actions would be taken as the user's");
        jtests.close();
    }

    @Test
    void startsANewTestByShowingOnceTheUserLoggedInByHandWithoutAModel(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        ShowingBrowser browser = new ShowingBrowser();
        browser.loginByHand = true;
        JTests jtests = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");

        jtests.chat("let me show you");
        BuildState waiting = awaitEnd(jtests);
        assertFalse(waiting.showing());
        assertEquals("PROBLEM " + Said.of("show.logInFirst").english(), lines(waiting).getLast());
        browser.loginByHand = false;
        jtests.confirmLoggedIn();
        int opens = browser.opens.get();

        jtests.chat("je vais te montrer");
        BuildState showing = awaitEnd(jtests);
        assertTrue(showing.showing(), String.valueOf(lines(showing)));
        assertEquals(opens, browser.opens.get(), "the window the user logged in is the one shown in, not opened again");
        browser.act(Browser.Shown.Kind.FILL, Target.of(Target.Kind.LABEL, "Search"), "Dune");
        // small talk and a question by a step's words are answered meanwhile
        assertEquals("INFO " + Said.of("chat.welcome").english(), lines(jtests.chat("thanks")).getLast());
        assertTrue(lines(jtests.chat("what does the search step do?")).getLast().startsWith("INFO Step 3"), String.valueOf(lines(jtests.state())));
        jtests.chat("c'est fini");
        BuildState done = awaitEnd(jtests);
        assertFalse(done.showing());
        assertTrue(browser.finished.get());
        assertEquals(List.of("Type “Dune” in “Search”"), captions(done), String.valueOf(lines(done)));
        assertTrue(lines(done).contains("DONE 1 step shown."), "a new test's steps counted and played: " + lines(done));
        assertEquals("DONE " + Said.of("builder.testStillWorks").english(), lines(done).getLast());
        assertTrue(done.login() != null && done.login().byHand(), "its login done by hand, step 2");
        jtests.close();
    }

    @Test
    void endsAShowingOfNothingQuietlyAndWhenAnotherTestIsCreated(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        ShowingBrowser browser = new ShowingBrowser();
        JTests jtests = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("let me show you");
        assertTrue(awaitEnd(jtests).showing(), String.valueOf(lines(jtests.state())));
        jtests.chat("done");
        BuildState done = awaitEnd(jtests);
        assertFalse(done.showing());
        assertEquals("INFO " + Said.of("chat.nothingShown").english(), lines(done).getLast());

        jtests.chat("let me show you");
        assertTrue(awaitEnd(jtests).showing());
        assertFalse(jtests.createTest(site.id(), "Another").showing(), "a new test is not shown into");
        jtests.close();
    }

    @Test
    void laughsAtJackoEvenBeforeATestIsChosen(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        assertEquals(List.of("USER Jacko a dit", "INFO Haha ! Super drôle !"), lines(jtests.chat("Jacko a dit")));
        for (String other : List.of("Jackou a dit", "Jacko a ditto", "Jacques a dit : clique")) {
            assertThrows(JTestsException.class, () -> jtests.chat(other), "only Jacko's own words: " + other);
        }
    }

    @Test
    void doesWhatAStepButtonAsksAsTheMessageItStandsFor(@TempDir Path folder) throws Exception {
        JTests typed = withTwoSteps(folder.resolve("typed"));
        JTests clicked = withTwoSteps(folder.resolve("clicked"));
        for (ChatCommand command : List.of(new ChatCommand.Rename(2, "Open the list of orders"), new ChatCommand.Move(3, 2, true),
                new ChatCommand.Move(2, 3, false), new ChatCommand.Remove(3), new ChatCommand.LoginByHand())) {
            int typedBefore = typed.state().chat().size(), clickedBefore = clicked.state().chat().size();
            BuildState byWords = typed.chat(command.said().english());
            BuildState byButton = clicked.chat(command);
            List<String> said = lines(byButton).subList(clickedBefore, byButton.chat().size());
            assertEquals(lines(byWords).subList(typedBefore, byWords.chat().size()), said, "the same lines in the chat");
            assertEquals("USER " + command.said().english(), said.getFirst(), "the words the button stands for");
            assertEquals(captions(byWords), captions(byButton));
            assertEquals(byWords.login(), byButton.login());
        }
        JTestsException byWords = assertThrows(JTestsException.class, () -> typed.chat("remove step 1"));
        JTestsException byButton = assertThrows(JTestsException.class, () -> clicked.chat(new ChatCommand.Remove(1)));
        assertEquals(byWords.getMessage(), byButton.getMessage(), "refused alike: step 1 opens the site");

        // asked while JTests works: enqueued under its words, then done as it was asked
        JTests busy = withTwoSteps(folder.resolve("busy"));
        assertTrue(busy.chat("Open them once more").working());
        BuildState enqueued = busy.chat(new ChatCommand.Rename(2, "Open the orders first"));
        // the builder may have said its next line already, as the state is read back: the line is there, not always last
        assertTrue(lines(enqueued).contains("QUEUED Enqueued: rename step 2: Open the orders first"), String.valueOf(lines(enqueued)));
        awaitEnd(busy);
        // the step added acts on none of the words asked: the message waits for the user's answer
        busy.chat("yes");
        BuildState done = awaitEnd(busy);
        for (int i = 0; i < 100 && done.chat().stream().noneMatch(line -> line.text().startsWith("Step 2 now reads: Open the orders first")); i++) {
            Thread.sleep(20);
            done = busy.state();
        }
        assertEquals("Open the orders first", done.steps().getFirst().action().caption());
    }

    /** A JTests on a workspace of its own, working on a test of two steps, 2 and 3, the chat's. */
    @Test
    void removesSeveralStepsAtOnceAndNeverAsksTheModelForStepsWhenAChangeIsUnclear(@TempDir Path folder) throws Exception {
        JTests jtests = withTwoSteps(folder);
        jtests.chat("Open them a third time");
        assertEquals(3, awaitEnd(jtests).steps().size());
        jtests.chat("rename step 3: Open them again");
        jtests.chat("rename step 4: Open them a third time");

        int before = jtests.state().chat().size();
        jtests.chat("delete the first 2 steps");
        // the model is asked for one edit, never for steps to add: a click is no edit, refused, and the orders JTests reads said
        BuildState unclear = awaitEnd(jtests);
        assertEquals(List.of("USER delete the first 2 steps", "INFO Reading that change of the steps with the model…", "PROBLEM " + ChatCommand.Unclear.HELP),
                lines(unclear).subList(before, unclear.chat().size()));
        assertEquals(3, unclear.steps().size(), "no step added, none removed");

        JTestsException missing = assertThrows(JTestsException.class, () -> jtests.chat("remove steps 3 to 9"));
        assertTrue(missing.getMessage().startsWith("There is no step 5"), missing.getMessage());
        assertEquals(3, jtests.state().steps().size(), "nothing removed when one of them is not there");

        BuildState removed = jtests.chat("remove steps 3 to 4, please");
        assertEquals(List.of("Open the orders"), captions(removed));
        assertEquals("Steps 3 and 4 removed: Open them again; Open them a third time.", removed.chat().getLast().text());
    }

    @Test
    void removesTheLastStepsMovesSeveralAndSwapsTwo(@TempDir Path folder) throws Exception {
        JTests jtests = withSteps(folder, "A", "B", "C", "D", "E");   // steps 2 to 6

        assertEquals("Steps 4 to 6 moved before step 2: the steps are numbered again.", lines(jtests.chat("move steps 4 to 6 before step 2")).getLast()
                .substring("DONE ".length()));
        assertEquals(List.of("C", "D", "E", "A", "B"), captions(jtests.state()));
        jtests.chat("move steps 2 and 3 to the end");
        assertEquals(List.of("E", "A", "B", "C", "D"), captions(jtests.state()));
        jtests.chat("déplace l'étape 2 en dernier");
        assertEquals(List.of("A", "B", "C", "D", "E"), captions(jtests.state()));
        assertEquals("DONE Steps 3 and 5 swapped: each is where the other was.", lines(jtests.chat("swap steps 3 and 5")).getLast());
        assertEquals(List.of("A", "D", "C", "B", "E"), captions(jtests.state()));
        JTestsException among = assertThrows(JTestsException.class, () -> jtests.chat("move steps 2 to 4 after step 3"));
        assertTrue(among.getMessage().startsWith("Step 3 is one of the steps moved"), among.getMessage());

        assertEquals("DONE Steps 5 and 6 removed: B; E.", lines(jtests.chat("remove the last 2 steps")).getLast());
        assertEquals(List.of("A", "D", "C"), captions(jtests.state()));
        JTestsException tooMany = assertThrows(JTestsException.class, () -> jtests.chat("remove the last 4 steps"));
        assertEquals("The test has 3 steps of its own, not 4: they are steps 2 to 4.", tooMany.getMessage());
        assertEquals("DONE Steps 3 and 4 removed: D; C.", lines(jtests.chat("remove everything after step 2, please")).getLast());
        assertEquals(List.of("A"), captions(jtests.state()));
        assertThrows(JTestsException.class, () -> jtests.chat("remove the steps after step 2"), "nothing after the last step");
        jtests.chat("undo");
        assertEquals(List.of("A", "D", "C"), captions(jtests.state()), "each order undone as one");
    }

    @Test
    void insertsTheStepsAskedWhereTheUserSaysAndChecksTheStepsAfterThem(@TempDir Path folder) throws Exception {
        JTests jtests = withSteps(folder, "A", "B");   // steps 2 and 3
        jtests.chat("after step 2: open them in between");
        BuildState inserted = awaitEnd(jtests);
        assertEquals(List.of("A", "Open the orders", "B"), captions(inserted), "inserted between A and B, B put back after it");
        List<String> said = lines(inserted);
        assertTrue(said.contains("INFO Going to step 2 out of sight, to insert before step 3…"), String.valueOf(said));
        assertTrue(said.contains("DONE The steps after it still work."), String.valueOf(said));
        assertEquals(captions(inserted), saved(jtests));

        jtests.chat("at the start: open them first");
        assertEquals(List.of("Open the orders", "A", "Open the orders", "B"), captions(awaitEnd(jtests)));
        jtests.chat("undo");
        assertEquals(List.of("A", "Open the orders", "B"), captions(jtests.state()), "an insert undone as one order");

        jtests.chat("after step 4: open them at the end");
        assertEquals(4, awaitEnd(jtests).steps().size(), "after the last step: added as any step");
    }

    @Test
    void insertsACheckAskedForThatTheSiteDoesNotPassAndBuildsPastIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                // what the site should say, and does not: the check the line asks for
                if (request.question().contains("verify that the orders say absent") && !request.question().contains("The step just done")) {
                    return "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"absent\",\"caption\":\"The orders say absent\"}";
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        jtests.chat("Open them again");
        assertEquals(2, awaitEnd(jtests).steps().size());

        jtests.chat("after step 2: verify that the orders say absent");
        BuildState inserted = awaitEnd(jtests);
        assertEquals(List.of("Open the orders", "The orders say absent", "Open the orders"), captions(inserted), "kept between them, the step after put back");
        List<String> said = lines(inserted);
        assertTrue(said.contains("PROBLEM Step 3 checks what the site does not do now: text \"Orders\" does not show “absent”. The check is kept as asked: "
                + "the test fails there until the site does it. If the check itself is wrong, say undo, or change step 3."), String.valueOf(said));
        assertTrue(said.contains("DONE The steps after it still work."), String.valueOf(said));
        assertEquals(Map.of(3, "text \"Orders\" does not show “absent”."), BuildSessionTest.english(inserted.failingChecks()));
        assertEquals(captions(inserted), saved(jtests), "saved with it");
    }

    @Test
    void findsAStepsCheckAgainForWhatTheUserSaysOrDropsIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        LanguageModel checks = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                String question = request.question();
                if (!question.contains("The step just done")) return CLICK_ORDERS.answer(request);
                if (question.contains("Check after the step just done: it never shows")) {
                    return "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"value\":\"absent\",\"caption\":\"Absent\"}";
                }
                String caption = question.contains("Check after the step just done: the orders are listed") ? "The orders are listed" : "The orders are shown";
                return "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"" + caption + "\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> checks, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        jtests.chat("Open them again");
        assertEquals(List.of("The orders are shown", "The orders are shown"), checks(awaitEnd(jtests)));

        jtests.chat("step 3 should check: the orders are listed");
        BuildState checked = awaitEnd(jtests);
        assertEquals(List.of("The orders are shown", "The orders are listed"), checks(checked));
        assertTrue(lines(checked).contains("INFO Doing step 3 again out of sight…"), String.valueOf(lines(checked)));
        assertTrue(lines(checked).contains("DONE Step 3 now checks: The orders are listed"), String.valueOf(lines(checked)));
        assertEquals("The orders are listed", workbench.library().plan(site.id(), "OpenOrders").steps().getLast().expected().caption(), "saved");

        // what the site should do, and does not now: kept as asked, never another check found instead
        jtests.chat("check at step 2: it never shows");
        BuildState failing = awaitEnd(jtests);
        assertEquals(List.of("Absent", "The orders are listed"), checks(failing), "the check asked for, kept");
        assertTrue(lines(failing).contains("DONE Step 2 now checks: Absent"), String.valueOf(lines(failing)));
        assertEquals("PROBLEM Step 2 checks what the site does not do now: text \"Orders\" does not show “absent”. The check is kept as asked: "
                + "the test fails there until the site does it. If the check itself is wrong, say undo, or change step 2.", lines(failing).getLast());
        assertEquals(Map.of(2, "text \"Orders\" does not show “absent”."), BuildSessionTest.english(failing.failingChecks()));

        assertEquals("DONE Step 2 no longer checks its result: Absent.", lines(jtests.chat("drop the check of step 2")).getLast());
        assertEquals(java.util.Arrays.asList(null, "The orders are listed"), checks(jtests.state()));
        assertEquals("DONE Step 3 no longer checks its result: The orders are listed. Step 2 had none.",
                lines(jtests.chat("supprime les vérifications des étapes 2 et 3")).getLast());
        JTestsException nothing = assertThrows(JTestsException.class, () -> jtests.chat("drop the check of step 2"));
        assertEquals("Step 2 has no expected result to drop.", nothing.getMessage());
        jtests.chat("undo");
        assertEquals(java.util.Arrays.asList(null, "The orders are listed"), checks(jtests.state()), "a drop undone as one order");
    }

    @Test
    void readsAChangeItCannotReadWithTheModelSaysItBackAndDoesItOnAYes(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> edits = new java.util.concurrent.ConcurrentLinkedQueue<>();
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (!request.system().contains("ONE edit")) return CLICK_ORDERS.answer(request);
                asked.add(request.question());
                String next = edits.poll();
                return next != null ? next : "{\"edit\":\"none\",\"reason\":\"No single edit.\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        for (String step : List.of("Open the orders", "Open the cart", "Check the cart", "Pay")) {
            jtests.chat(step);
            awaitEnd(jtests);
        }
        for (int i = 0; i < 4; i++) jtests.chat("rename step " + (i + 2) + ": " + List.of("Open the orders", "Open the cart", "Check the cart", "Pay").get(i));

        // a step that is not there refused, and asked again with the reason
        edits.add("{\"edit\":\"remove\",\"steps\":[9]}");
        edits.add("Here it is: {\"edit\":\"remove\",\"steps\":[3,4]}");
        jtests.chat("remove the steps where the cart is shown");
        BuildState read = awaitEnd(jtests);
        assertEquals("INFO I read: “remove steps 3 and 4”.\n• step 3: Open the cart\n• step 4: Check the cart\nDo it? Say “yes”, or “no”.",
                lines(read).getLast(), "several steps listed, one a line");
        assertEquals(4, read.steps().size(), "nothing done before the yes");
        assertTrue(asked.getFirst().contains("Step 2: Open the orders. Does: click"), asked.getFirst());
        assertTrue(asked.getFirst().contains("The first step is step 2, the last step is step 5."), "opening the site not listed: " + asked.getFirst());
        assertTrue(asked.get(1).contains("There is no step 9 to edit: the test's steps are 2 to 5"), asked.get(1));
        assertTrue(asked.get(1).contains("Your previous answer, {\"edit\":\"remove\",\"steps\":[9]}, was refused"), "its own answer shown: " + asked.get(1));
        jtests.chat("no");

        // the same answer refused again: no third try, the user told at once
        int before = asked.size();
        edits.add("{\"edit\":\"remove\",\"steps\":[9]}");
        edits.add("{\"edit\": \"remove\", \"steps\": [9]}");
        edits.add("{\"edit\":\"remove\",\"steps\":[5]}");
        jtests.chat("remove the steps where we pay");
        assertEquals("PROBLEM " + ChatCommand.Unclear.HELP, lines(awaitEnd(jtests)).getLast());
        assertEquals(before + 2, asked.size(), "asked twice, not three times");
        edits.clear();
        edits.add("{\"edit\":\"remove\",\"steps\":[3,4]}");
        jtests.chat("remove the steps where the cart is shown");
        awaitEnd(jtests);

        BuildState done = jtests.chat("yes");
        assertEquals(List.of("Open the orders", "Pay"), captions(done));
        assertEquals("USER remove steps 3 and 4", lines(done).get(lines(done).size() - 2), "the order the yes stood for, as if typed");
        jtests.chat("undo");
        assertEquals(4, jtests.state().steps().size(), "undone as the order it stood for");

        edits.add("{\"edit\":\"swap\",\"steps\":[2,5]}");
        jtests.chat("swap the first step with the last one");
        awaitEnd(jtests);
        // a question about the steps, asked before answering, keeps the change said back
        assertTrue(lines(jtests.chat("what does step 5 do?")).getLast().startsWith("INFO Step 5: Pay"));
        assertEquals("INFO Nothing changed: the change I read is dropped.", lines(jtests.chat("non")).getLast());
        assertEquals(List.of("Open the orders", "Open the cart", "Check the cart", "Pay"), captions(jtests.state()));
        assertEquals("INFO Nothing waits for a yes: say what the test should do, or a change of its steps.", lines(jtests.chat("yes")).getLast());

        // another message drops the change said back — "move step 5 first", once its step is numbered, read with no model
        jtests.chat("move the payment step first");
        assertTrue(lines(awaitEnd(jtests)).getLast().startsWith("INFO I read: “move step 5 to the start” (step 5: Pay)"));
        assertTrue(lines(jtests.chat("rename step 2: Orders")).contains("INFO The change I read, “move step 5 to the start”, is dropped: nothing done."));
        assertEquals("INFO Nothing waits for a yes: say what the test should do, or a change of its steps.", lines(jtests.chat("ok")).getLast());

        // "undo" while a change waits drops it, and undoes nothing
        jtests.chat("remove the payment step");
        assertEquals("INFO I read: “remove step 5” (step 5: Pay).\nDo it? Say “yes”, or “no”.", lines(awaitEnd(jtests)).getLast(),
                "the step its words name alone, read with no model");
        assertEquals("INFO Nothing changed: the change I read is dropped.", lines(jtests.chat("undo")).getLast());
        assertEquals("Orders", jtests.state().steps().getFirst().action().caption(), "the rename before it is not undone");

        // none read: the orders JTests reads
        jtests.chat("remove the steps that are slow");
        assertEquals("PROBLEM " + ChatCommand.Unclear.HELP, lines(awaitEnd(jtests)).getLast());
        // numbered in part — two steps have the cart —: the model asked the sentence as it was said
        jtests.chat("move the payment step before the cart step");
        awaitEnd(jtests);
        assertTrue(asked.getLast().contains("move the payment step before the cart step"), asked.getLast());
        assertEquals(4, jtests.state().steps().size());
    }

    @Test
    void doesAChangeReadByTheModelOnlyOnTheTestItWasReadOnAndOnlyOnAYesSentOnceItWasSaid(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch answer = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean slow = new java.util.concurrent.atomic.AtomicBoolean();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (!request.system().contains("ONE edit")) return CLICK_ORDERS.answer(request);
                if (slow.get()) {
                    try {
                        answer.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                }
                return "{\"edit\":\"remove\",\"steps\":[3]}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        jtests.chat("Open them again");
        awaitEnd(jtests);

        // the test changed on its own page since: the change read is not done on it
        jtests.chat("remove the step that opens them again");
        awaitEnd(jtests);
        jtests.editTest(site.id(), "OpenOrders", List.of(new PlanEdit(0, "Orders", false), new PlanEdit(1, "Again", false)));
        assertEquals("PROBLEM The test changed since I read that: nothing done. Say the change again.", lines(jtests.chat("yes")).getLast());
        assertEquals(2, jtests.state().steps().size());

        // a yes sent while the model still reads answers nothing: it came before the question
        slow.set(true);
        jtests.chat("remove the step that opens them again");
        assertTrue(jtests.chat("yes").working());
        answer.countDown();
        BuildState after = awaitEnd(jtests);
        for (int i = 0; i < 100 && lines(after).stream().noneMatch(line -> line.contains("came before")); i++) {
            Thread.sleep(20);
            after = jtests.state();
        }
        assertTrue(lines(after).contains("INFO That “yes” came before the change I read: nothing done. Read it, then answer."), String.valueOf(lines(after)));
        assertEquals(2, after.steps().size(), "nothing removed");
        assertEquals(List.of("Orders"), captions(jtests.chat("yes")), "the yes sent once it was said does it");
    }

    /** Each step's expected result, by its explanation: null for a step without one. */
    private static List<String> checks(BuildState state) {
        return state.steps().stream().map(step -> step.expected() == null ? null : step.expected().caption()).toList();
    }

    @Test
    void duplicatesStepsThenPlaysTheTestAndSaysTheStepsWithoutChangingThem(@TempDir Path folder) throws Exception {
        JTests jtests = withSteps(folder, "A", "B", "C");   // steps 2 to 4
        jtests.chat("duplicate steps 2 and 3");
        BuildState done = awaitEnd(jtests);
        assertEquals(List.of("A", "B", "A", "B", "C"), captions(done));
        List<String> said = lines(done);
        assertTrue(said.contains("DONE Steps 2 and 3 done again: they are steps 4 and 5, the steps after them numbered again."), String.valueOf(said));
        assertEquals("DONE The test's steps still work.", said.getLast());
        assertEquals(captions(done), saved(jtests));
        jtests.chat("undo");
        assertEquals(List.of("A", "B", "C"), captions(jtests.state()), "undone as one order");
        assertTrue(lines(jtests.chat("redo")).getLast().startsWith("DONE Redone: "));
        assertEquals(List.of("A", "B", "A", "B", "C"), captions(jtests.state()), "redone as one order");
        assertEquals(captions(jtests.state()), saved(jtests));
        jtests.chat("undo");
        jtests.chat("repeat step 4");
        assertEquals(List.of("A", "B", "C", "C"), captions(awaitEnd(jtests)));

        int before = jtests.state().chat().size();
        BuildState shown = jtests.chat("show the steps");
        assertFalse(shown.working());
        assertEquals(List.of("USER show the steps", "INFO The test's steps:\n1. Opens the site: https://app.example/home\n"
                + "2. A (click text \"Orders\").\n3. B (click text \"Orders\").\n4. C (click text \"Orders\").\n"
                + "5. C (click text \"Orders\")."), lines(shown).subList(before, shown.chat().size()));
        assertEquals("INFO Step 3: B (click text \"Orders\").", lines(jtests.chat("what does step 3 do?")).getLast());
        assertEquals("INFO Step 1 opens the site: https://app.example/home", lines(jtests.chat("que fait l'étape 1 ?")).getLast());
        assertThrows(JTestsException.class, () -> jtests.chat("what does step 9 do?"));
        assertEquals(4, jtests.state().steps().size(), "nothing changed");
    }

    @Test
    void replacesAValueEverywhereAndDoesSeveralChecksAsOneOrder(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> edits = new java.util.concurrent.ConcurrentLinkedQueue<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                String question = request.question();
                if (request.system().contains("ONE edit")) return edits.poll();
                if (question.contains("The step just done")) {
                    return question.contains("Check after the step just done")
                            ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Checked\"}"
                            : question.contains("The step just done: fill")
                            ? "{\"action\":\"expect_text\",\"target\":{\"by\":\"text\",\"text\":\"Hello\"},\"value\":\"Hello Alice\",\"caption\":\"It greets Alice\"}"
                            : "{\"action\":\"done\"}";
                }
                return question.contains("Type the name")
                        ? "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Name\"},\"value\":\"Alice\",\"caption\":\"Type Alice\"}"
                        : CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Type the name");
        awaitEnd(jtests);
        jtests.chat("Open the orders");
        BuildState built = awaitEnd(jtests);
        assertEquals("Alice", built.steps().getFirst().action().value());
        assertEquals("Hello Alice", built.steps().getFirst().expected().value());

        jtests.chat("use 'Bob' instead of 'Alice' everywhere");
        BuildState replaced = awaitEnd(jtests);
        assertEquals("Bob", replaced.steps().getFirst().action().value());
        assertEquals("Type Bob", replaced.steps().getFirst().action().caption());
        assertEquals("Hello Bob", replaced.steps().getFirst().expected().value());
        assertEquals("It greets Bob", replaced.steps().getFirst().expected().caption());
        assertTrue(lines(replaced).contains("DONE “Alice” is now “Bob” in step 2."), String.valueOf(lines(replaced)));
        assertEquals("DONE The test's steps still work.", lines(replaced).getLast());
        assertEquals("Bob", workbench.library().plan(site.id(), "OpenOrders").steps().getFirst().action().value(), "saved");
        jtests.chat("use 'Zed' instead of 'Nobody' everywhere");
        assertEquals("PROBLEM No step types, chooses or checks “Nobody”: nothing changed.", lines(awaitEnd(jtests)).getLast());
        jtests.chat("use '{{password}}' instead of 'Bob' everywhere");
        assertEquals("PROBLEM That value stands for the site's login: a test types it from the login, never as a value.", lines(awaitEnd(jtests)).getLast());
        assertEquals("Bob", jtests.state().steps().getFirst().action().value(), "no stand-in for the login typed as a value");
        jtests.chat("undo");
        assertEquals("Alice", jtests.state().steps().getFirst().action().value(), "undone as one order");
        assertTrue(lines(jtests.chat("redo")).getLast().startsWith("DONE Redone: "));
        assertEquals("Hello Bob", jtests.state().steps().getFirst().expected().value(), "redone as one order, the check too");
        assertEquals("Bob", workbench.library().plan(site.id(), "OpenOrders").steps().getFirst().action().value(), "redone, saved");
        jtests.chat("undo");

        // a step the model read that has none of the user's words, while another has them: said before the yes
        edits.add("{\"edit\":\"remove\",\"steps\":[3]}");
        jtests.chat("remove the step where Alice is typed");
        assertEquals("INFO I read: “remove step 3” (step 3: Open the orders).\nStep 3 has none of your words, step 2 (Type Alice) has: "
                + "if you meant it, say “no”, then name the steps by their numbers.\nDo it? Say “yes”, or “no”.", lines(awaitEnd(jtests)).getLast());
        jtests.chat("no");
        assertEquals(2, jtests.state().steps().size());
        // a step its words name alone: named by its number, read by the chat itself, said back all the same
        int asked = edits.size();
        jtests.chat("remove the step that types the name");
        assertEquals("INFO I read: “remove step 2” (step 2: Type Alice).\nDo it? Say “yes”, or “no”.", lines(awaitEnd(jtests)).getLast());
        assertEquals(asked, edits.size(), "no model asked");
        jtests.chat("no");
        // a sentence that may be a change of the steps or steps to add: the chat asks which
        jtests.chat("type Bob instead of Alice");
        assertEquals("INFO Is that a change of the test's steps, or steps to add after them? Say “change” or “add”.", lines(jtests.state()).getLast());
        assertTrue(lines(jtests.chat("show the steps")).getLast().startsWith("INFO The test's steps:"), "a question keeps it");
        edits.add("{\"edit\":\"change\",\"step\":2,\"request\":\"type Bob\"}");
        jtests.chat("change");
        assertTrue(lines(awaitEnd(jtests)).getLast().startsWith("INFO I read: “change step 2: type Bob” (step 2: Type Alice)."), String.valueOf(lines(jtests.state())));
        jtests.chat("no");
        jtests.chat("type Bob instead of Alice");
        jtests.chat("ajoute");
        assertEquals(3, awaitEnd(jtests).steps().size(), "taken as a step to add: " + lines(jtests.state()));
        jtests.chat("undo");
        jtests.chat("type Bob instead of Alice");
        jtests.chat("redo");
        assertTrue(lines(awaitEnd(jtests)).contains("INFO Your sentence “type Bob instead of Alice” is dropped: nothing done."), String.valueOf(lines(jtests.state())));
        jtests.chat("undo");
        assertEquals(2, jtests.state().steps().size());

        // another kind of edit than the sentence's verb asks: said before the yes
        edits.add("{\"edit\":\"check\",\"step\":2,\"request\":\"what it typed\"}");
        jtests.chat("copy the step where the name is typed");
        assertEquals("INFO I read: “step 2 should check: what it typed” (step 2: Type Alice — its check “It greets Alice” replaced).\n"
                + "I read a check, while your sentence says “copy”: if that is not what you meant, say “no”, then say it with the step numbers.\n"
                + "Do it? Say “yes”, or “no”.", lines(awaitEnd(jtests)).getLast());
        jtests.chat("no");

        // several checks read from one sentence, said back, done on a yes, undone as one
        edits.add("{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":2,\"request\":\"what the step did\"},"
                + "{\"edit\":\"check\",\"step\":3,\"request\":\"what the step did\"}]}");
        jtests.chat("add a check after every step");
        assertEquals("INFO I read: “steps 2 and 3 should each check: what the step did”.\n• step 2: Type Alice "
                + "— its check “It greets Alice” replaced\n• step 3: Open the orders\nDo it? Say “yes”, or “no”.", lines(awaitEnd(jtests)).getLast());
        jtests.chat("yes");
        BuildState checked = awaitEnd(jtests);
        assertEquals(List.of("Checked", "Checked"), checks(checked), String.valueOf(lines(checked)));
        assertTrue(lines(checked).contains("INFO Edit 2 of 2: step 3 should check: what the step did…"), String.valueOf(lines(checked)));
        jtests.chat("undo");
        assertEquals(java.util.Arrays.asList("It greets Alice", null), checks(jtests.state()), "the several checks undone as one order");
        assertTrue(lines(jtests.chat("redo")).getLast().startsWith("DONE Redone: "));
        assertEquals(List.of("Checked", "Checked"), checks(jtests.state()), "redone as one order");
    }

    @Test
    void findsSeveralChecksInOnePlayOfTheTestTheStepsBetweenPlayedOn(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> edits = new java.util.concurrent.ConcurrentLinkedQueue<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (request.system().contains("ONE edit")) return edits.poll();
                return request.question().contains("Check after the step just done")
                        ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Checked\"}"
                        : CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        JTests jtests = new JTests(visible -> browser, settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        for (String asked : List.of("Open the orders", "Open them again", "Open them once more")) {
            jtests.chat(asked);
            awaitEnd(jtests);
        }
        assertEquals(3, jtests.state().steps().size());

        // steps 2 and 4, given in the other order: step 3 is played on between them, never the test from its start again
        edits.add("{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":4,\"request\":\"what the step did\"},"
                + "{\"edit\":\"check\",\"step\":2,\"request\":\"what the step did\"}]}");
        jtests.chat("add a check after every step");
        awaitEnd(jtests);
        int opened = browser.opens.get();
        jtests.chat("yes");
        BuildState done = awaitEnd(jtests);
        assertEquals(java.util.Arrays.asList("Checked", null, "Checked"), checks(done), String.valueOf(lines(done)));
        assertEquals(opened + 1, browser.opens.get(), "the site opened once for both checks: " + lines(done));
        assertTrue(lines(done).contains("INFO Doing step 4 again, on from step 2…"), String.valueOf(lines(done)));
        assertEquals(List.of("Checked", "Checked"), workbench.library().plan(site.id(), "OpenOrders").steps().stream()
                .map(PlanStep::expected).filter(java.util.Objects::nonNull).map(BrowserStep::caption).toList(), "saved with every step");
        jtests.chat("undo");
        assertEquals(java.util.Arrays.asList(null, null, null), checks(jtests.state()), "undone as one order");
        jtests.close();
    }

    /** A test of three steps that click, from step 2, a check of steps 2 and 4 said back: the model's check holds. */
    private record ThreeSteps(JTests jtests, BuildSessionTest.FakeBrowser browser, Workbench workbench, Site site) {}

    /** {@code onTheFirstCheck}: what happens as the model is asked for the first check. */
    private static ThreeSteps threeSteps(Path folder, java.util.function.BiConsumer<JTests, BuildSessionTest.FakeBrowser> onTheFirstCheck) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> edits = new java.util.concurrent.ConcurrentLinkedQueue<>();
        java.util.concurrent.atomic.AtomicReference<JTests> made = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean checking = new java.util.concurrent.atomic.AtomicBoolean();
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (request.system().contains("ONE edit")) return edits.poll();
                if (request.question().contains("Check after the step just done")) {
                    if (!checking.getAndSet(true)) onTheFirstCheck.accept(made.get(), browser);
                    return "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Checked\"}";
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> browser, settings -> model, ModelSettingsStore.inMemory(), workbench);
        made.set(jtests);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        for (String asked : List.of("Open the orders", "Open them again", "Open them once more")) {
            jtests.chat(asked);
            awaitEnd(jtests);
        }
        edits.add("{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":2,\"request\":\"what the step did\"},"
                + "{\"edit\":\"check\",\"step\":4,\"request\":\"what the step did\"}]}");
        jtests.chat("add a check after every step");
        awaitEnd(jtests);
        return new ThreeSteps(jtests, browser, workbench, site);
    }

    @Test
    void keepsEveryStepWhenAStepBetweenTwoChecksNoLongerWorks(@TempDir Path folder) throws Exception {
        ThreeSteps test = threeSteps(folder, (jtests, browser) -> browser.failClicks = true);
        test.jtests().chat("yes");
        BuildState done = awaitEnd(test.jtests());
        assertTrue(lines(done).stream().anyMatch(line -> line.startsWith("PROBLEM Step 3 no longer works on the site")), String.valueOf(lines(done)));
        assertEquals(java.util.Arrays.asList("Checked", null, null), checks(done), "the check found kept, every step put back");
        assertEquals(3, test.workbench().library().plan(test.site().id(), "OpenOrders").steps().size(), "saved with every step");
        test.jtests().close();
    }

    @Test
    void keepsEveryStepWhenStopIsAskedBetweenTwoChecks(@TempDir Path folder) throws Exception {
        ThreeSteps test = threeSteps(folder, (jtests, browser) -> jtests.stopWork());
        test.jtests().chat("yes");
        BuildState done = awaitEnd(test.jtests());
        assertEquals(3, done.steps().size(), String.valueOf(lines(done)));
        assertEquals(null, done.steps().get(2).expected(), "step 4 not checked after the stop");
        assertEquals(3, test.workbench().library().plan(test.site().id(), "OpenOrders").steps().size(), "saved with every step");
        assertTrue(lines(done).stream().noneMatch(line -> line.contains("Doing step 4")), String.valueOf(lines(done)));
        test.jtests().close();
    }

    /** A test with steps of these captions, from step 2: no login. */
    private static JTests withSteps(Path folder, String... captions) throws Exception {
        JTests jtests = withTwoSteps(folder);
        for (int i = 2; i < captions.length; i++) {
            jtests.chat("Open them once more");
            awaitEnd(jtests);
        }
        for (int i = 0; i < captions.length; i++) jtests.chat("rename step " + (i + 2) + ": " + captions[i]);
        for (int i = captions.length; i < 2; i++) jtests.chat("remove step " + (captions.length + 2));
        assertEquals(List.of(captions), captions(jtests.state()));
        return jtests;
    }

    @Test
    void undoesAndRedoesTheOrdersOfTheChatOneByOne(@TempDir Path folder) throws Exception {
        // "Open the orders" began the test, "Open them again" added step 3
        JTests jtests = withTwoSteps(folder);
        jtests.chat("rename step 3: Second");
        assertEquals(List.of("Second"), captions(jtests.chat("remove step 2")));

        BuildState undone = jtests.chat("undo");
        assertEquals(List.of("USER undo", "DONE Undone: remove step 2. Say “redo” to do it again."), lastTwo(undone));
        assertEquals(List.of("Open the orders", "Second"), captions(undone));
        assertEquals(captions(undone), saved(jtests), "saved as it is shown");
        assertEquals("DONE Undone: rename step 3: Second. Say “redo” to do it again.", lines(jtests.chat("undo")).getLast());
        assertEquals(List.of("Open the orders", "Open the orders"), captions(jtests.state()));
        assertEquals("DONE Undone: Open them again. Say “redo” to do it again.", lines(jtests.chat("annule")).getLast(),
                "the builder's order undone whole");
        assertEquals(List.of("Open the orders"), captions(jtests.state()));
        assertEquals("DONE Undone: Open the orders. Say “redo” to do it again.", lines(jtests.chat("undo")).getLast(),
                "the order that began the test: the test new again");
        assertEquals(List.of(), captions(jtests.state()));
        assertTrue(lines(jtests.chat("undo")).getLast().startsWith("INFO Nothing to undo"), "nothing before the test began");
        assertEquals("DONE Redone: Open the orders.", lines(jtests.chat("redo")).getLast());

        assertEquals("DONE Redone: Open them again.", lines(jtests.chat("redo")).getLast());
        jtests.chat("redo");
        assertEquals("DONE Redone: remove step 2.", lines(jtests.chat("Redo, please")).getLast());
        assertEquals(List.of("Second"), captions(jtests.state()));
        assertEquals(List.of("Second"), saved(jtests));
        assertTrue(lines(jtests.chat("redo")).getLast().startsWith("INFO Nothing to redo"));

        // a new order after an undo: what was undone can no longer be redone
        jtests.chat("undo");
        jtests.chat("rename step 2: First");
        assertTrue(lines(jtests.chat("redo")).getLast().startsWith("INFO Nothing to redo"));
        assertEquals(List.of("First", "Second"), captions(jtests.state()));

        // the test changed on its own page since: the chat's history no longer holds, and nothing is put back over it
        jtests.editTest("shop", "OpenOrders", List.of(new PlanEdit(1, "Second only", true)));
        assertTrue(lines(jtests.chat("undo")).getLast().startsWith("INFO Nothing to undo"));
        assertEquals(List.of("Second only"), saved(jtests));
    }

    private static List<String> lastTwo(BuildState state) {
        List<String> all = lines(state);
        return all.subList(all.size() - 2, all.size());
    }

    private static List<String> saved(JTests jtests) {
        return jtests.workbench().library().plan("shop", "OpenOrders").steps().stream().map(step -> step.action().caption()).toList();
    }

    private static JTests withTwoSteps(Path folder) throws Exception {
        java.nio.file.Files.createDirectories(folder);
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        jtests.chat("Open them again");
        assertEquals(2, awaitEnd(jtests).steps().size());
        return jtests;
    }

    private static List<String> lines(BuildState state) {
        return state.chat().stream().map(line -> line.kind() + " " + line.text()).toList();
    }

    @Test
    void playsTheStepsAgainBeforeAddingWhatTheMessageAloneSays(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel recording = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                asked.add(request.question());
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> browser, settings -> recording, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        assertEquals(List.of("Open the orders"), captions(jtests.state()));

        browser.performed.clear();
        asked.clear();
        jtests.chat("Then look at the first one");
        BuildState done = awaitEnd(jtests);
        List<String> said = done.chat().stream().map(ChatEntry::text).toList();
        assertTrue(said.contains("Playing steps 1 to 2 out of sight, to add after step 2…"), String.valueOf(said));
        assertTrue(said.contains("Steps 1 to 2 done: the new actions go after step 2."), String.valueOf(said));
        assertEquals("Open the orders", browser.performed.getFirst().caption(), "step 2 played again before the model is asked");
        assertTrue(asked.getFirst().startsWith("Request of the person:\nThen look at the first one\n\n"),
                "the model works on the message alone: " + asked.getFirst());
        assertEquals("Open the orders\nThen: Then look at the first one", done.request(), "the test's record keeps every message");

        asked.clear();
        jtests.chat("1. Open them\n2. Open them once more");
        BuildState two = awaitEnd(jtests);
        assertEquals(4, two.steps().size(), "one step for each numbered line, after the two there were");
        assertTrue(asked.stream().anyMatch(question -> question.startsWith("Request of the person:\nOpen them once more\n")), "each line asked alone");
    }

    @Test
    void buildsAndShowsASavedTestWhereTheSiteIsNow(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        // the site at its new address answers on its www.
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser() {
            @Override
            public PageSnapshot snapshot() { return new PageSnapshot("https://www.test.example/home", "Home", "- link \"Orders\""); }
        };
        JTests jtests = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        workbench.library().save(site.id(), TestPlan.ofActions("OpenOrders", "Open the orders", java.net.URI.create("https://app.example/home"),
                List.of(), false, null, List.of(new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/orders?all", "Go to the orders"))));

        workbench.sites().save(site.id(), "Shop", "https://test.example/home");
        BuildState chosen = jtests.chooseTest(site.id(), "OpenOrders");
        assertEquals("https://test.example/home", chosen.url());
        assertEquals("https://test.example/orders?all", chosen.steps().getFirst().action().value(), "its pages at their paths there");

        jtests.startDemo(java.time.Duration.ZERO);
        for (int i = 0; i < 200 && !jtests.state().demo().over(); i++) Thread.sleep(20);
        assertEquals(List.of("https://test.example/home", "https://test.example/orders?all"),
                browser.performed.stream().map(BrowserStep::value).toList(), "the demo goes where the site is");
        jtests.stopDemo();

        // the steps played again where the site answers, on its www.: the test follows it there, and is saved so
        jtests.chat("Open the orders");
        BuildState done = awaitEnd(jtests);
        assertEquals(List.of("Go to the orders", "Open the orders"), captions(done), String.valueOf(done.chat()));
        TestPlan saved = workbench.library().plan(site.id(), "OpenOrders");
        assertEquals(java.net.URI.create("https://test.example/home"), saved.url());
        assertEquals(java.net.URI.create("https://www.test.example"), saved.origin());
        assertEquals("https://www.test.example/orders?all", saved.steps().getFirst().action().value());
        String source = workbench.library().source(site.id(), "OpenOrders");
        assertTrue(source.contains("static final String SITE_URL = siteUrl(\"https://test.example/home\");"), source);
        assertTrue(source.contains("page.navigate(onTheSite(\"/orders?all\"));"), source);
    }

    @Test
    void givesTheModelTheSiteMapAndRefusesAnAddressItDoesNotKnow(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> answers = new java.util.ArrayDeque<>(List.of(
                "{\"action\":\"navigate\",\"value\":\"https://app.example/all-orders\",\"caption\":\"Go to the orders\"}",
                "{\"action\":\"navigate\",\"value\":\"https://app.example/orders/item?...\",\"caption\":\"Go to an order\"}",
                "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}",
                "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"The orders are shown\"}"));
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel scripted = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                String next = answers.poll();
                return next != null ? next : "{\"action\":\"done\",\"summary\":\"Done.\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> scripted, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        workbench.workspace().writeSiteMap(site.id(), SiteMapMarkdown.write(new SiteMap(
                "https://app.example", "2026-12-09 10:00", "", List.of(
                        new SiteMap.Page("/home", "Home", List.of("Welcome"), List.of(),
                                List.of(new SiteMap.Link("Orders", "/orders"))),
                        new SiteMap.Page("/orders", "Orders", List.of("Your orders"), List.of(), List.of()),
                new SiteMap.Page("/orders/item?…", "Order", List.of(), List.of(), List.of())),
                "The orders are under Orders.")));

        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        BuildState done = awaitEnd(jtests);

        assertEquals(List.of("Open the orders"), captions(done), "the click, once the made-up address was refused");
        assertTrue(asked.getFirst().contains("What JTests knows of the site's pages, its map:"), asked.getFirst());
        assertTrue(asked.getFirst().contains("- /orders — Orders — Your orders (from this page: the link \"Orders\")"), asked.getFirst());
        assertTrue(asked.getFirst().contains("The orders are under Orders."), "the person's notes too");
        assertTrue(asked.get(1).contains("https://app.example/all-orders is not one of the pages JTests found on this site. Its pages: /home, /orders,"),
                asked.get(1));
        assertTrue(asked.get(2).contains("https://app.example/orders/item?... is no address"), "the map's mark for any query is no address: " + asked.get(2));
    }

    @Test
    void goesToAPageALinkNamesThoughTheAnalysisDidNotReadIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> answers = new java.util.ArrayDeque<>(List.of(
                "{\"action\":\"navigate\",\"value\":\"https://app.example/calendar\",\"caption\":\"Go to the calendar\"}"));
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel scripted = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                String next = answers.poll();
                return next != null ? next : "{\"action\":\"done\",\"summary\":\"Done.\"}";
            }

            @Override
            public String describe() { return "fake"; }

            @Override
            public boolean isSmall() { return true; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> scripted, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        SiteMap map = new SiteMap("https://app.example", "2026-12-30 10:00", "", List.of(new SiteMap.Page("/home", "Home", List.of("Welcome"), List.of(),
                List.of(new SiteMap.Link("Calendar", "/calendar")))), "");
        assertTrue(map.complete(), "nothing else is missing");
        workbench.workspace().writeSiteMap(site.id(), SiteMapMarkdown.write(map));

        jtests.createTest(site.id(), "OpenCalendar");
        jtests.chat("Open the calendar");

        assertEquals(List.of("Go to the calendar"), captions(awaitEnd(jtests)));
        assertTrue(asked.getFirst().contains("- /calendar — Calendar"), asked.getFirst());
        assertTrue(asked.stream().noneMatch(question -> question.contains("is not one of the pages JTests found")), "its link names it: it is offered, so taken");
    }

    /** What a model is asked for "{sentence}", its answers those, "done" after them: its English is asked of a small one. */
    private static List<String> askedFor(String sentence, boolean small, boolean helped, Path folder, String... answers) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> next = new java.util.ArrayDeque<>(List.of(answers));
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel scripted = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                String answer = next.poll();
                return answer != null ? answer : "{\"action\":\"done\",\"summary\":\"Done.\"}";
            }

            @Override
            public String describe() { return "fake"; }

            @Override
            public boolean isSmall() { return small; }

            @Override
            public boolean isHelpedByEnglish() { return helped; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> scripted, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        jtests.createTest(workbench.sites().save("", "Shop", "https://app.example/home").id(), "French");
        jtests.chat(sentence);
        awaitEnd(jtests);
        return asked;
    }

    @Test
    void tellsASmallModelAFrenchRequestInEnglish(@TempDir Path folder) throws Exception {
        List<String> small = askedFor("Ouvre les commandes", true, true, folder.resolve("small"), "Open the orders");
        assertEquals("Ouvre les commandes", small.getFirst(), "its English, asked once");
        assertTrue(small.get(1).startsWith("Request of the person:\nOpen the orders\n"), small.get(1));
        assertEquals(1, small.stream().filter("Ouvre les commandes"::equals).count());

        List<String> larger = askedFor("Ouvre les commandes", false, true, folder.resolve("larger"), "Open the orders");
        assertEquals("Ouvre les commandes", larger.getFirst(), "its English, for the words that match");
        assertTrue(larger.get(1).startsWith("Request of the person:\nOuvre les commandes\n"), "a larger model reads French: " + larger.get(1));

        List<String> alone = askedFor("Ouvre les commandes", false, false, folder.resolve("alone"));
        assertTrue(alone.getFirst().startsWith("Request of the person:\nOuvre les commandes\n"), "not asked for its English");

        List<String> check = askedFor("Va voir les commandes", true, true, folder.resolve("check"), "Check that the orders are shown");
        assertTrue(check.get(1).startsWith("Request of the person:\nVa voir les commandes\n"), "an order made a check is no translation: " + check.get(1));
    }

    @Test
    void neverTypesTheEnglishOfAValue(@TempDir Path folder) throws Exception {
        List<String> asked = askedFor("Saisis bonjour dans le message", true, true, folder, "Enter hello in the message",
                "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"Message\"},\"value\":\"hello\",\"caption\":\"Write it\"}");
        assertTrue(asked.get(1).startsWith("Request of the person:\nEnter hello in the message\n"), asked.get(1));
        assertTrue(asked.get(2).startsWith("Request of the person:\nSaisis bonjour dans le message\n"), asked.get(2));
        assertTrue(asked.get(2).contains("written exactly as the person wrote it"), asked.get(2));
    }

    @Test
    void tellsTheSitesPagesWhenAnAddressIsMadeUp() {
        SiteMap map = new SiteMap("https://www.saucedemo.com", "2026-12-09 10:00", "", List.of(
                new SiteMap.Page("/inventory.html", "Swag Labs", List.of("Products"), List.of(), List.of()),
                new SiteMap.Page("/inventory-item.html?…", "Swag Labs", List.of(), List.of(), List.of())), "");
        String answer = "{\"action\":\"navigate\",\"value\":\"/inventory-item.html?product=Sauce Labs Backpack\",\"caption\":\"Go\"}";
        assertEquals("\"/inventory-item.html?product=Sauce Labs Backpack\" is not a URL. Its pages: /inventory.html, /inventory-item.html (reached by its link only)."
                + " Navigate only to one of them, its address exactly as written — or click the link that leads there.",
                StepAsker.withThePages("\"/inventory-item.html?product=Sauce Labs Backpack\" is not a URL.", answer, map));
        assertEquals("The target finds 0 elements.", StepAsker.withThePages("The target finds 0 elements.", "{\"action\":\"click\"}", map), "only a navigate's");
        assertEquals("Not a URL.", StepAsker.withThePages("Not a URL.", answer, SiteMap.NONE), "only with a map");
    }

    @Test
    void saysWhenTheElementOfAStepHasNoneOfTheWordsAsked(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "LogOut");

        jtests.chat("log out");
        BuildState done = awaitEnd(jtests);
        assertEquals(1, done.steps().size(), "the step is kept");
        assertTrue(done.chat().stream().anyMatch(line -> line.text().equals(
                "Step 2 acts on text \"Orders\", which has none of your words: if it is not what you meant, say undo.")),
                done.chat().stream().map(ChatEntry::text).toList().toString());

        jtests.chat("open the orders");
        BuildState again = awaitEnd(jtests);
        assertEquals(1, again.chat().stream().filter(line -> line.text().contains("none of your words")).count(), "said of that step only");
    }

    @Test
    void tellsTheTestsFirstPageAndTakesItThoughTheMapLacksIt(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel goesHome = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                return request.question().contains("The step just done")
                        ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Welcome\"},\"caption\":\"Shown\"}"
                        : "{\"action\":\"navigate\",\"value\":\"https://app.example/home\",\"caption\":\"Go back home\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> goesHome, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        // a complete map that never reached the page the test starts on
        workbench.workspace().writeSiteMap(site.id(), SiteMapMarkdown.write(new SiteMap(
                "https://app.example", "2026-12-09 10:00", "", List.of(
                        new SiteMap.Page("/orders", "Orders", List.of("Your orders"), List.of(), List.of())), "")));

        jtests.createTest(site.id(), "GoHome");
        jtests.chat("go back to the home page");
        BuildState done = awaitEnd(jtests);

        assertTrue(asked.getFirst().contains("The test's first page (where it starts, the site's home): https://app.example/home"), asked.getFirst());
        assertEquals(List.of("Go back home"), captions(done), "the first page taken, though the map does not list it: " + asked);
    }

    @Test
    void refusesNoAddressAgainstAPartialMap(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        LanguageModel navigates = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                return request.question().contains("The step just done")
                        ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Shown\"}"
                        : "{\"action\":\"navigate\",\"value\":\"https://app.example/all-orders\",\"caption\":\"Go to the orders\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> navigates, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        workbench.workspace().writeSiteMap(site.id(), SiteMapMarkdown.write(new SiteMap("https://app.example", "2026-12-09 10:00",
                "The site asks for a login: give it, then analyse the site again.",
                List.of(new SiteMap.Page("/home", "Sign in", List.of(), List.of(), List.of())), "")));

        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        BuildState done = awaitEnd(jtests);
        assertEquals(List.of("Go to the orders"), captions(done), "a map made without the login knows only some pages: no address is refused");
    }

    @Test
    void saysWhenANavigationLandsOnAnotherAddresssPage(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        LanguageModel madeUp = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                return request.question().contains("The step just done")
                        ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Shown\"}"
                        : "{\"action\":\"navigate\",\"value\":\"https://app.example/contact-us\",\"caption\":\"Go to the contact page\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        // a site that answers any address with its home page, as many do
        BuildSessionTest.FakeBrowser homeAnywhere = new BuildSessionTest.FakeBrowser() {
            volatile String at = "https://app.example/home";

            @Override
            public Login open(URI url, Credentials credentials) {
                at = "https://app.example/home";
                return super.open(url, credentials);
            }

            @Override
            public PageSnapshot snapshot() { return new PageSnapshot(at, "Home", "- link \"Orders\""); }

            @Override
            public void perform(BrowserStep step) throws BrowserException {
                super.perform(step);
                if (step.action() == StepAction.NAVIGATE) at = step.value();
            }
        };
        JTests jtests = new JTests(visible -> homeAnywhere, settings -> madeUp, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");

        jtests.createTest(site.id(), "Contact");
        jtests.chat("contact us");
        BuildState done = awaitEnd(jtests);
        assertEquals(List.of("Go to the contact page"), captions(done), "the step is kept");
        assertTrue(done.chat().stream().anyMatch(line -> line.text().equals(
                "Step 2 goes to /contact-us, which shows the same page as /home: if it is not what you meant, say undo.")),
                "but said: " + done.chat().stream().map(ChatEntry::text).toList());
    }

    @Test
    void stopsAtOnceWhileTheModelIsStillThinking(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch asked = new java.util.concurrent.CountDownLatch(1);
        LanguageModel thinking = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                asked.countDown();
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ModelException("Interrupted while fake was answering.");
                }
                throw new AssertionError("the model's answer is given up");
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> thinking, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        assertTrue(asked.await(5, java.util.concurrent.TimeUnit.SECONDS), "the model is asked");

        long stoppedAt = System.nanoTime();
        jtests.stopWork();
        BuildState stopped = awaitEnd(jtests);
        assertTrue(System.nanoTime() - stoppedAt < 2_000_000_000L, "stopped without waiting for the model's answer");
        assertFalse(stopped.working());
        List<String> said = stopped.chat().stream().map(line -> line.kind() + " " + line.text()).toList();
        assertTrue(said.contains("INFO Stopping…") && said.contains("INFO Stopped."), String.valueOf(said));
        assertTrue(said.stream().noneMatch(line -> line.startsWith("PROBLEM")), "a stop is no problem: " + said);
        assertEquals(List.of(), stopped.steps());
    }

    @Test
    void goesOnWithSeveralEditsThatWaitedForTheLoginAsTheyWereNeverAsTheirWords(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> edits = new java.util.concurrent.ConcurrentLinkedQueue<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (request.system().contains("ONE edit")) return edits.poll();
                return request.question().contains("Check after the step just done")
                        ? "{\"action\":\"expect_visible\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Checked\"}"
                        : CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        browser.loginForm = true;
        JTests first = new JTests(visible -> browser, settings -> model, ModelSettingsStore.inMemory(), workbench);
        first.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        first.createTest(site.id(), "OpenOrders");
        first.giveLogin(site.id(), "someone", "secret");
        first.chat("Open the orders");
        awaitEnd(first);
        first.chat("Open them again");
        assertEquals(2, awaitEnd(first).steps().size());
        first.close();

        // another session, as after a restart: the test's login not given yet
        BuildSessionTest.FakeBrowser again = new BuildSessionTest.FakeBrowser();
        again.loginForm = true;
        Workbench restarted = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> again, settings -> model, ModelSettingsStore.inMemory(), restarted);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        jtests.chooseTest(site.id(), "OpenOrders");
        edits.add("{\"edit\":\"several\",\"edits\":[{\"edit\":\"check\",\"step\":3,\"request\":\"what the step did\"},"
                + "{\"edit\":\"check\",\"step\":4,\"request\":\"what the step did\"}]}");
        jtests.chat("add a check after every step");
        assertTrue(lines(awaitEnd(jtests)).getLast().startsWith("INFO I read: “steps 3 and 4 should each check"), String.valueOf(lines(jtests.state())));
        jtests.chat("yes");
        BuildState waiting = awaitEnd(jtests);
        assertEquals(ChatEntry.Kind.LOGIN_NEEDED, waiting.chat().getLast().kind(), String.valueOf(lines(waiting)));

        jtests.giveLogin(site.id(), "someone", "secret");
        BuildState done = awaitEnd(jtests);
        assertEquals(List.of("Checked", "Checked"), checks(done), "both edits done, as they were said back: " + lines(done));
        jtests.close();
    }

    @Test
    void asksOnceWhatASentenceIsEvenWhenItThenWaitsForTheLogin(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        browser.loginForm = true;
        JTests first = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        first.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        first.createTest(site.id(), "OpenOrders");
        first.giveLogin(site.id(), "someone", "secret");
        first.chat("Open the orders");
        assertEquals(1, awaitEnd(first).steps().size());
        first.close();

        // another session, as after a restart: the test's login not given yet
        BuildSessionTest.FakeBrowser again = new BuildSessionTest.FakeBrowser();
        again.loginForm = true;
        JTests jtests = new JTests(visible -> again, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(),
                new Workbench(new Workspace(folder), COMPILER, Map::of));
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        jtests.chooseTest(site.id(), "OpenOrders");
        jtests.chat("click Invoices instead of Orders");
        assertEquals("INFO Is that a change of the test's steps, or steps to add after them? Say “change” or “add”.", lines(jtests.state()).getLast());
        jtests.chat("add");
        assertEquals(ChatEntry.Kind.LOGIN_NEEDED, awaitEnd(jtests).chat().getLast().kind(), String.valueOf(lines(jtests.state())));
        jtests.giveLogin(site.id(), "someone", "secret");
        BuildState done = awaitEnd(jtests);
        assertEquals(2, done.steps().size(), "added once the login is given, without asking again: " + lines(done));
        assertEquals(1, lines(done).stream().filter(line -> line.contains("Is that a change")).count(), String.valueOf(lines(done)));
        jtests.close();
    }

    @Test
    void aSentenceSaidWhileJTestsWorksIsScrubbedOfTheLogin(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                try {
                    release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.giveLogin(site.id(), "someone", "Tr0ub4dor-3");
        jtests.chat("Open the orders");
        BuildState queued = jtests.chat("type Tr0ub4dor-3 in the search box");
        BuildState answered = jtests.chat("undo");
        release.countDown();
        awaitEnd(jtests);
        for (BuildState state : List.of(queued, answered, jtests.state())) {
            assertTrue(lines(state).stream().noneMatch(line -> line.contains("Tr0ub4dor-3")), String.valueOf(lines(state)));
        }
        assertTrue(lines(queued).contains("QUEUED Enqueued: type {{password}} in the search box"), String.valueOf(lines(queued)));
        jtests.close();
    }

    @Test
    void aPageShowingTheUsernameIsScrubbedBeforeTheModelReadsItInATestWithoutLoginSteps(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        // a test made before the site's login was given: it has no login steps
        JTests before = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        before.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        before.createTest(site.id(), "OpenOrders");
        before.chat("Open the orders");
        awaitEnd(before);
        before.close();

        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                asked.add(request.system() + "\n" + request.question());
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser() {
            @Override
            public PageSnapshot snapshot() {
                return new PageSnapshot("https://app.example/home", "Home", "- text \"Welcome, alice.martin\"\n- link \"Orders\"");
            }
        }, settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        jtests.giveLogin(site.id(), "alice.martin", "Tr0ub4dor-3");
        jtests.chooseTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders again");
        awaitEnd(jtests);
        assertFalse(asked.isEmpty(), "the model was asked");
        assertTrue(asked.stream().noneMatch(text -> text.contains("alice.martin")), String.valueOf(asked));
        jtests.close();
    }

    @Test
    void neverAsksWhatAnEnqueuedSentenceIsItIsTakenAsSent(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean slow = new java.util.concurrent.atomic.AtomicBoolean();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (slow.get()) {
                    try {
                        release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        slow.set(true);
        jtests.chat("Open them again");
        jtests.chat("click Invoices instead of Orders");
        BuildState queued = jtests.chat("click Bills instead of Orders");
        assertTrue(lines(queued).contains("QUEUED Enqueued: click Bills instead of Orders"), String.valueOf(lines(queued)));
        slow.set(false);
        release.countDown();
        BuildState held = awaitEnd(jtests);
        // step 3 acts on none of the words asked: the messages waiting wait for the user's answer
        assertTrue(lines(held).contains("INFO Your 2 next messages wait for your answer about step 3: say undo to take back what the message before them added, or yes to go on with them."),
                String.valueOf(lines(held)));
        assertEquals(2, held.steps().size(), "steps 2 and 3 only: none built on a step the user may take back");
        jtests.chat("yes");
        BuildState done = awaitEnd(jtests);
        for (int i = 0; i < 100 && done.steps().size() < 4; i++) {
            Thread.sleep(20);
            done = awaitEnd(jtests);
        }
        assertEquals(4, done.steps().size(), "both enqueued sentences taken as steps to add: " + lines(done));
        assertTrue(lines(done).stream().noneMatch(line -> line.contains("Is that a change")), String.valueOf(lines(done)));
        jtests.close();
    }

    @Test
    void takesBackTheStepAskedAboutOnCancelThenGoesOnWithTheMessagesWaiting(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean slow = new java.util.concurrent.atomic.AtomicBoolean();
        LanguageModel model = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (slow.get()) {
                    try {
                        release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        slow.set(true);
        // acts on "Orders", none of these words: the chat asks, and the message after it waits
        jtests.chat("Open them again");
        jtests.chat("Show the orders");
        slow.set(false);
        release.countDown();
        BuildState held = awaitEnd(jtests);
        assertTrue(lines(held).contains("INFO Your next message waits for your answer about step 3: say undo to take back what the message before it added, or yes to go on."),
                String.valueOf(lines(held)));

        jtests.chat("cancel");
        BuildState done = awaitEnd(jtests);
        for (int i = 0; i < 100 && done.chat().stream().noneMatch(line -> line.text().equals("Show the orders")); i++) {
            Thread.sleep(20);
            done = awaitEnd(jtests);
        }
        List<String> said = lines(done);
        int undone = said.indexOf("USER cancel");
        assertTrue(undone > 0 && said.subList(undone, said.size()).contains("USER Show the orders"), "step 3 taken back, then the message taken: " + said);
        jtests.close();
    }

    /** A model slow on its next answers once {@code slow} is set, until {@code release} is counted down: a message sent meanwhile is enqueued. */
    private static LanguageModel slowClicks(java.util.concurrent.atomic.AtomicBoolean slow, java.util.concurrent.CountDownLatch release) {
        return new LanguageModel() {
            @Override
            public String answer(ModelRequest request) throws ModelException {
                if (slow.get()) {
                    try {
                        release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                    }
                }
                return CLICK_ORDERS.answer(request);
            }

            @Override
            public String describe() { return "fake"; }
        };
    }

    @Test
    void keepsNoTestWithNothingInItOnceItsFirstOrderIsUndone(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        assertEquals(List.of("OpenOrders"), workbench.library().tests(site.id()).stream().map(SavedTest::name).toList());

        jtests.chat("undo");
        assertEquals(List.of(), workbench.library().tests(site.id()), "nothing in it: not kept");
        assertEquals("OpenOrders", jtests.state().testName(), "Build still on the new test");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        assertEquals(List.of("OpenOrders"), workbench.library().tests(site.id()).stream().map(SavedTest::name).toList(), "saved again with its step");
        jtests.close();
    }

    @Test
    void forgetsTheMessagesHeldForATestWhenAnotherIsOpened(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean slow = new java.util.concurrent.atomic.AtomicBoolean();
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> slowClicks(slow, release), ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        int oneMessage = awaitEnd(jtests).steps().size();
        slow.set(true);
        jtests.chat("Open them again");
        jtests.chat("Show the orders");
        slow.set(false);
        release.countDown();
        assertTrue(lines(awaitEnd(jtests)).stream().anyMatch(line -> line.contains("waits for your answer")), "held");

        jtests.createTest(site.id(), "OtherOrders");
        jtests.chat("Open the orders");
        BuildState other = awaitEnd(jtests);
        Thread.sleep(300);
        other = awaitEnd(jtests);
        assertEquals("OtherOrders", other.testName());
        assertEquals(oneMessage, other.steps().size(), "only its own message built: " + lines(other));
        assertTrue(lines(other).stream().noneMatch(line -> line.contains("Show the orders")), "the first test's message forgotten: " + lines(other));
        jtests.close();
    }

    @Test
    void takesTheMessagesHeldEvenWhenTheAnswerIsRefused(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean slow = new java.util.concurrent.atomic.AtomicBoolean();
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> slowClicks(slow, release), ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        awaitEnd(jtests);
        slow.set(true);
        jtests.chat("Open them again");
        jtests.chat("Show the orders");
        slow.set(false);
        release.countDown();
        assertTrue(lines(awaitEnd(jtests)).stream().anyMatch(line -> line.contains("waits for your answer")), "held");

        // an answer that cannot be done: refused, and the message that waited is taken all the same
        assertThrows(JTestsException.class, () -> jtests.chat("remove step 9"));
        BuildState done = awaitEnd(jtests);
        for (int i = 0; i < 100 && done.chat().stream().noneMatch(line -> line.text().equals("Show the orders")); i++) {
            Thread.sleep(20);
            done = awaitEnd(jtests);
        }
        assertTrue(lines(done).contains("USER Show the orders"), "the message held taken: " + lines(done));
        jtests.close();
    }

    @Test
    void goesOnWithTheMessageThatWaitedForTheLogin(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        browser.loginForm = true;
        JTests jtests = new JTests(visible -> browser, settings -> CLICK_ORDERS, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");

        jtests.createTest(site.id(), "OpenOrders");
        jtests.chat("Open the orders");
        BuildState stopped = awaitEnd(jtests);
        assertTrue(stopped.chat().getLast().text().contains("JTests goes on with your message"), stopped.chat().getLast().text());
        assertEquals(ChatEntry.Kind.LOGIN_NEEDED, stopped.chat().getLast().kind(), "the page offers to give the login on that line");
        assertEquals("login-needed", stopped.chat().getLast().kind().jsonName());
        assertEquals(List.of(), stopped.steps());

        jtests.giveLogin(site.id(), "someone", "secret");
        BuildState done = awaitEnd(jtests);
        List<String> said = done.chat().stream().map(ChatEntry::text).toList();
        assertTrue(said.contains("The login is given: JTests goes on with your message."), String.valueOf(said));
        assertEquals("Open the orders", said.get(said.indexOf("The login is given: JTests goes on with your message.") + 1), "the message said again");
        assertTrue(done.login() != null, "the login is step 2");
        assertEquals(List.of("Open the orders"), captions(done));

        jtests.giveLogin(site.id(), "someone", "secret");
        assertEquals(done.chat().size(), jtests.state().chat().size(), "nothing waits any more: a login given again does nothing");
    }

    static BuildState awaitEnd(JTests jtests) throws InterruptedException {
        for (int i = 0; i < 200 && jtests.state().working(); i++) Thread.sleep(20);
        return jtests.state();
    }

    private static List<String> captions(BuildState state) {
        return state.steps().stream().map(step -> step.action().caption()).toList();
    }

    /** The steps' captions once the model gave those answers, in turn, to "Open the orders" on a page with a link "Orders" and a button "Save". */
    private static List<String> stepsAfter(Path folder, String... answers) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), COMPILER, Map::of);
        java.util.Queue<String> next = new java.util.ArrayDeque<>(List.of(answers));
        LanguageModel scripted = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                String answer = next.poll();
                return answer != null ? answer : "{\"action\":\"done\",\"summary\":\"Done.\"}";
            }

            @Override
            public String describe() { return "fake"; }
        };
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser() {
            @Override
            public PageSnapshot snapshot() {
                return new PageSnapshot("https://app.example/home", "Home", "- link \"Orders\"\n- button \"Save\"", "- link \"Orders\"\n- button \"Save\"");
            }
        }, settings -> scripted, ModelSettingsStore.inMemory(), workbench);
        jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        jtests.createTest(workbench.sites().save("", "Shop", "https://app.example/home").id(), "Orders");
        jtests.chat("Open the orders");
        return captions(awaitEnd(jtests));
    }

    @Test
    void keepsTheStepLookedAtAgainWhenNothingBetterComes(@TempDir Path folder) throws Exception {
        String save = "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"button\",\"name\":\"Save\"},\"caption\":\"Save it\"}";
        String orders = "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"link\",\"name\":\"Orders\"},\"caption\":\"Open them\"}";
        assertEquals("Open them", stepsAfter(folder.resolve("better"), save, orders).getFirst(), "looked at again, for the one meant");
        assertEquals("Save it", stepsAfter(folder.resolve("last"), "no step", "{\"action\":\"fly\"}", save).getFirst(), "the last answer the model is asked for");
        assertEquals("Save it", stepsAfter(folder.resolve("worse"), save, "no step", "no step").getFirst(), "nothing usable after it");
    }
}
