package org.jtools.jtests.core.variant;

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
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.port.Browsers;
import org.junit.jupiter.api.Test;

/** What the player refuses before it opens a browser, and what it takes as the base's page. */
class VariantPlayerTest {

    private static final Browsers NO_BROWSER = new Browsers() {
        @Override
        public org.jtools.jtests.core.port.Browser launch(boolean visible) {
            throw new AssertionError("no browser opened");
        }

        @Override
        public org.jtools.jtests.core.port.Browser launchToMap() {
            throw new AssertionError("no browser opened");
        }
    };

    @Test
    void refusesATestLoggedInByHandBeforeOpeningAnything() {
        TestPlan byHand = new TestPlan("PayRent", "", URI.create("https://bank.example/"), null, List.of(), true, null, List.of());
        VariantPlayer player = new VariantPlayer(NO_BROWSER, Credentials.none());
        assertThrows(JTestsException.class, () -> player.playVariants(byHand, new StoppableWork("stopped"), (done, of) -> {}));
    }

    @Test
    void takesTheSamePageOnTheSitesTermsTheValuesTypedAndTheNumbersAside() {
        VariantPlayer.Comparison compared = new VariantPlayer.Comparison(URI.create("https://bank.example"), "Rent", "Éloïse");
        PageReaction base = reaction("https://bank.example/transfers/57?ref=Rent", 200, "Transfer 57", List.of("Transfer sent", "Reference: Rent"), List.of("Rent is on its way."));
        assertTrue(compared.samePage(base, reaction("https://bank.example/transfers/58?ref=x", 200, "Transfer 58", List.of("Transfer sent", "Reference: Éloïse"),
                List.of("Another message"))), "an id, a counter, the value said back, the messages: the same page");
        assertFalse(compared.samePage(base, reaction("https://bank.example/transfers", 0, "Transfer 57", List.of("Transfer sent", "Reference: Rent"), List.of())), "no page served");
        assertFalse(compared.samePage(base, reaction("https://bank.example/transfer/new", 422, "Transfer", List.of("New transfer"), List.of())));
        assertFalse(compared.samePage(base, reaction("https://bank.example/#/error", 200, "Transfer 57", List.of("Transfer sent", "Reference: Rent"), List.of())),
                "a route is a page of its own");
        assertEquals("Transfer sent:", compared.plain("Transfer sent: Rent"));
        assertEquals("Rental 0", compared.plain("Rental 12"), "a value inside a word stays");
    }

    @Test
    void offersAChecksWordsWithoutTheNumbersThatMayChangeFirst() {
        assertEquals("is on its way.", VariantPlayer.withoutNumbers("Transfer #58 is on its way."));
        assertEquals("Above your daily limit of", VariantPlayer.withoutNumbers("Above your daily limit of 1000."));
        assertEquals("Order 12", VariantPlayer.withoutNumbers("Order 12"), "too few words without it: as it is");
        assertEquals("Saved", VariantPlayer.withoutNumbers("Saved"));
    }

    /**
     * A browser that plays a script: each step's caption names what happens when it is done — "fails" throws, and the
     * page it shows after it, by caption — and the same browser serves the base's play and the variant's, told apart
     * by the value typed.
     */
    private static final class ScriptedBrowser implements org.jtools.jtests.core.port.Browser {
        private final java.util.function.Function<BrowserStep, PageReaction> after;
        private final java.util.function.Predicate<BrowserStep> fails;
        private static final PageReaction FORM = VariantPlayerTest.reaction("https://bank.example/transfer", 200, "Bank", List.of("New transfer"), List.of());
        private PageReaction now = FORM;

        ScriptedBrowser(java.util.function.Predicate<BrowserStep> fails, java.util.function.Function<BrowserStep, PageReaction> after) {
            this.fails = fails;
            this.after = after;
        }

        @Override public Login open(URI url, Credentials credentials) { throw new UnsupportedOperationException(); }
        @Override public void openForLoginByHand(URI url, Credentials credentials) { now = FORM; }
        @Override public PageSnapshot snapshot() { throw new UnsupportedOperationException(); }
        @Override public boolean asksForLogin() { return false; }
        @Override public Login logIn(Credentials credentials) { throw new UnsupportedOperationException(); }
        @Override public PageDom dom() { throw new UnsupportedOperationException(); }
        @Override public byte[] screenshot() { return new byte[0]; }
        @Override public int count(Target target) { return 1; }
        @Override public void highlight(BrowserStep step, int number) {}
        @Override public void clearHighlight() {}
        @Override public void close() {}

        @Override
        public FieldLimits limits(Target target) {
            return new FieldLimits("textbox", "", true, "", "", "", 2, 18, "", List.of(), false);
        }

        @Override
        public boolean holds(Target target, String value) { return true; }

        @Override
        public void perform(BrowserStep step) throws BrowserException {
            if (fails.test(step)) throw new BrowserException(step.caption() + " failed");
            PageReaction shown = after.apply(step);
            if (shown != null) now = shown;
        }

        @Override
        public PageReaction reaction() { return now; }
    }

    private static final BrowserStep REFERENCE = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Reference"), "Rent", "Type the reference");
    private static final BrowserStep SENT = new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "h2"), "Reference: Rent", "The reference is said back");
    private static final BrowserStep CONTINUE = new BrowserStep(StepAction.CLICK, Target.role("button", "Continue"), null, "Continue");
    private static final BrowserStep DONE = new BrowserStep(StepAction.CLICK, Target.role("link", "Done"), null, "Done");
    private static final TestPlan TRANSFER = new TestPlan("PayRent", "", URI.create("https://bank.example/transfer"), null,
            List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Username"), "{{username}}", "Type the username")), false, null,
            List.of(new PlanStep(REFERENCE, SENT), PlanStep.of(CONTINUE), PlanStep.of(DONE)));
    private static final PageReaction SENT_PAGE = reaction("https://bank.example/transfer/sent/57", 200, "Bank", List.of("Transfer sent"), List.of());

    /**
     * The variant that types "Café" as the reference, on a site that passes the base and, once that value is typed,
     * fails the steps {@code failsOnceTyped} names.
     */
    private static VariantPlayer.Outcome played(java.util.function.Predicate<BrowserStep> failsOnceTyped) throws Exception {
        boolean[] typed = {false};
        ScriptedBrowser browser = new ScriptedBrowser(step -> {
            if (step.action() == StepAction.FILL && "Café".equals(step.value())) typed[0] = true;
            return typed[0] && failsOnceTyped.test(step);
        }, step -> step.caption().equals("Continue") ? SENT_PAGE : null);
        VariantPlayer player = new VariantPlayer(new Browsers() {
            @Override
            public org.jtools.jtests.core.port.Browser launch(boolean visible) { return browser; }
        }, new Credentials("alice", "secret"));
        VariantPlayer.Base base = player.playBase(TRANSFER, new StoppableWork("stopped"));
        TestPlan plan = LimitVariants.withValue(TRANSFER, 0, "Café", "PayRentStep3Accents");
        return player.play(base, new Variant("PayRentStep3Accents", 3, Variant.Family.LIMIT, "accents", plan),
                new StoppableWork("stopped"));
    }

    @Test
    void skipsTheChangedStepsOwnCheckOfTheValueTheTestTyped() throws Exception {
        assertEquals(VariantPlayer.Verdict.SAME, played(step -> false).verdict());
        assertEquals(VariantPlayer.Verdict.SAME, played(step -> step == SENT).verdict(), "it looks for “Rent”, which the test typed: not the site's doing");
    }

    @Test
    void tellsAStepThatCouldNoLongerBeDoneByItsNumberTheLoginCounted() throws Exception {
        VariantPlayer.Outcome outcome = played(step -> step.caption().equals("Done"));
        assertEquals(VariantPlayer.Verdict.STEP_NOT_DONE, outcome.verdict());
        assertEquals(5, outcome.stepNumber(), "opening 1, the login 2, the reference 3, Continue 4, Done 5");
        assertTrue(outcome.why().english().contains("Done failed"));
    }

    @Test
    void cutsAVariantKeptWithItsLoginAtTheStepNumberedTheLoginCounted() throws Exception {
        VariantPlayer.Outcome outcome = played(step -> step.caption().equals("Done"));
        TestPlan kept = Variants.keptPlan(new VariantPlayer.Outcome(outcome.variant(), outcome.verdict(), outcome.stepNumber(), outcome.base(),
                outcome.seen(), outcome.why(), List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Transfer sent"), null,
                        "Sent")), List.of()), 0);
        assertEquals(3, kept.steps().size(), "the reference, Continue, then the check in place of Done");
        assertEquals(StepAction.EXPECT_VISIBLE, kept.steps().get(2).action().action());
        assertEquals(1, kept.loginSteps().size());
    }

    @Test
    void walksAtRandomOnlyOnTheSitesLinksAndButtonsNeverOutOfTheSessionNorWhatDeletes() {
        URI origin = URI.create("https://bank.example");
        org.jtools.jtests.core.port.Browser.PageOutline outline = new org.jtools.jtests.core.port.Browser.PageOutline("https://bank.example/", 200, "Bank",
                List.of(), List.of("button \"Save\"", "button \"Delete the account\"", "button \"Yes, delete\"", "button \"Close the account\"",
                        "button \"Annuler la commande\"", "checkbox \"Newsletter\"", "switch \"Dark mode\"", "textbox \"Name\"", "tab \"Savings\""), List.of(
                        new org.jtools.jtests.core.port.Browser.OutlineLink(0, "Orders", "/orders", "https://bank.example/orders", true),
                        new org.jtools.jtests.core.port.Browser.OutlineLink(1, "Log out", "/logout", "https://bank.example/logout", true),
                        new org.jtools.jtests.core.port.Browser.OutlineLink(2, "Partner", "https://other.example/", "https://other.example/", true),
                        new org.jtools.jtests.core.port.Browser.OutlineLink(3, "Hidden", "/hidden", "https://bank.example/hidden", false)));
        assertEquals(List.of("link \"Orders\"", "button \"Save\"", "tab \"Savings\""),
                RandomWalks.choices(outline, origin, Credentials.none()).stream().map(step -> step.target().describe()).toList(),
                "never what deletes, whatever its name starts with, nor a box or a switch a page of settings keeps at once");
        assertEquals(List.of("button \"Save\"", "tab \"Savings\""),
                RandomWalks.choices(outline, origin, new Credentials("Orders", "secret")).stream().map(step -> step.target().describe()).toList(),
                "never a link or a button whose name shows the login: its caption would carry it to the page");
    }

    @Test
    void neverClicksWhatTakesAwayInFrenchEitherAccentsWithinTheWords() {
        URI origin = URI.create("https://shop.example");
        org.jtools.jtests.core.port.Browser.PageOutline outline = new org.jtools.jtests.core.port.Browser.PageOutline("https://shop.example/", 200, "Boutique", List.of(), List.of(
                        "button \"Retirer du panier\"", "button \"Enlever\"", "button \"Réinitialiser l’application\"", "button \"Détruire\"",
                        "button \"Purger le cache\"", "button \"Prélever\"", "button \"Ajouter au panier\""), List.of());
        assertEquals(List.of("button \"Prélever\"", "button \"Ajouter au panier\""),
                RandomWalks.choices(outline, origin, Credentials.none()).stream().map(step -> step.target().describe()).toList(),
                "an accented letter is part of its word: “Prélever” holds no “lever”, and is clicked");
    }

    @Test
    void pressesEnterOnlyInAFieldOfTheFormThatButtonSends() {
        org.jtools.jtests.core.port.Browser.OutlineForm search = new org.jtools.jtests.core.port.Browser.OutlineForm("Search",
                List.of(new org.jtools.jtests.core.port.Browser.OutlineField("searchbox \"Search\"", "search", false)), "button \"Go\"", 0, List.of("button \"Go\""));
        org.jtools.jtests.core.port.Browser.OutlineForm transfer = new org.jtools.jtests.core.port.Browser.OutlineForm("",
                List.of(new org.jtools.jtests.core.port.Browser.OutlineField("textbox \"Reference\"", "", false)), "button \"Send\"", 1,
                List.of("button \"Back\"", "button \"Send\""));
        org.jtools.jtests.core.port.Browser.PageOutline page = new org.jtools.jtests.core.port.Browser.PageOutline("https://bank.example/transfer", 200, "Bank",
                List.of(), List.of(), List.of(search, transfer), List.of(), List.of());
        Target reference = Target.of(Target.Kind.LABEL, "Reference");
        assertTrue(RouteVariants.sendsWithEnter(page, reference, Target.role("button", "Send")));
        assertFalse(RouteVariants.sendsWithEnter(page, reference, Target.role("button", "Back")), "a button that does not send the form");
        assertFalse(RouteVariants.sendsWithEnter(page, reference, Target.role("button", "Go")), "another form's");
    }

    @Test
    void startsTheWalksFromThePagesTheTestReachesSpreadOverIt() {
        PageReaction stays = reaction("https://bank.example/a", 0, "Bank", List.of(), List.of());
        PageReaction comes = reaction("https://bank.example/b", 200, "Bank", List.of(), List.of());
        TestPlan plan = new TestPlan("Long", "", URI.create("https://bank.example/"), null, List.of(), false, null,
                java.util.stream.IntStream.range(0, 6).mapToObj(i -> PlanStep.of(CONTINUE)).toList());
        Map<Integer, PageReaction> reactions = new java.util.HashMap<>();
        reactions.put(1, comes);
        for (int number = 2; number <= 7; number++) reactions.put(number, number % 2 == 0 ? comes : stays);
        // the first page (-1), then steps 2, 4 and 6 reached pages (indexes 0, 2, 4): three walks, the first, one near it, the last
        assertEquals(List.of(-1, 0, 4), RandomWalks.walksFrom(new VariantPlayer.Base(plan, Map.of(), reactions)));
    }

    @Test
    void refusesATestThatTypesTheLoginWhenNoneWasGiven() {
        VariantPlayer player = new VariantPlayer(NO_BROWSER, Credentials.none());
        JTestsException refused = assertThrows(JTestsException.class, () -> player.playBase(TRANSFER, new StoppableWork("stopped")));
        assertTrue(refused.getMessage().contains("login"), refused.getMessage());
    }

    private static PageReaction reaction(String url, int status, String title, List<String> headings, List<String> messages) {
        return new PageReaction(url, status, title, headings, messages, List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
