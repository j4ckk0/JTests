package org.jtools.jtests.core.document;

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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.prompt.Passages.Passage;
import org.jtools.jtests.core.prompt.ProposalPrompt;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A suite proposed from a document: read in parts, proposed tests chosen, each built in the document's suite. */
class DocumentsTest {

    /** A manual of the tests' fake shop, written for these tests: its login printed, as manuals do. */
    static final String MANUAL = """
            # The tea shop's manual

            ## Logging in
            Log in with your username and password. Our test account is alice.tester with s3cret-Pa55.
            A wrong password shows "Wrong username or password".

            ## The basket
            - Add a box of tea from its page with *Add to basket*.
            - The basket's badge counts the boxes in it.

            ## Paying
            Pay with a card; an expired card is refused with "Card expired".
            """;

    private static final TestExecutor NO_RUNS = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, java.nio.file.Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    private Workbench workbench;
    private Site shop;
    private final List<String> asked = new ArrayList<>();

    @BeforeEach
    void shop(@TempDir Path folder) {
        workbench = new Workbench(new Workspace(folder), NO_RUNS, Map::of);
        shop = workbench.sites().save("", "Tea shop", "https://shop.example/");
        workbench.sites().setLogin(shop.id(), "alice.tester", "s3cret-Pa55");
        workbench.library().save(shop.id(), new TestPlan("AddTea", "Add a box of tea to the basket and check that the badge counts 1",
                URI.create("https://shop.example/"), null, List.of(), false, null,
                List.of(PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("button", "Add to basket"), null, "Add it")))));
    }

    /** A model that answers each part with the lines given, in turn, and keeps what it was asked. */
    private LanguageModel answering(String... answers) {
        return new LanguageModel() {
            private int next;

            @Override
            public String answer(ModelRequest request) {
                asked.add(request.question());
                return next < answers.length ? answers[next++] : "- none";
            }

            @Override
            public String describe() { return "scripted"; }

            @Override
            public int maxPageChars() { return 160; }
        };
    }

    private static Documents.Reading waitFor(Documents documents, String site) throws InterruptedException {
        long until = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (documents.reading(site).running() && System.nanoTime() < until) Thread.sleep(20);
        return documents.reading(site);
    }

    @Test
    void proposesTestsFromEachPartOnceEachNeverTheSitesOwnNorItsLoginAndBuildsThemIntoTheDocumentsSuite() throws Exception {
        Documents documents = new Documents(workbench.workspace(), workbench.sites(), workbench.library(), () -> answering(
                "Here are the tests:\n- Log in with a wrong password and check that \"Wrong username or password\" is shown\n"
                        + "- Log in as alice.tester; open the profile and check that it names alice.tester\n- Open the profile; click Edit and check that the form is shown",
                "1. Add a box of tea to the basket and check that the badge counts 1\n2) Add two boxes of tea and check that the badge counts 2",
                "- Pay with an expired card and check that \"Card expired\" is shown\n- Add two boxes of tea and check that the badge counts 2"), site -> "");
        String name = documents.start(shop.id(), "docs/Tea shop manual.md", MANUAL.getBytes(StandardCharsets.UTF_8));
        assertEquals("TeaShopManual", name);
        Documents.Reading read = waitFor(documents, shop.id());
        assertFalse(read.running());
        assertEquals(read.of(), read.done(), "every part read");
        assertTrue(read.of() >= 3, "a part for each section, the model's context being small: " + read.of());
        assertTrue(asked.stream().noneMatch(question -> question.contains("s3cret-Pa55") || question.contains("alice.tester")),
                "the site's login is taken out of the document before the model reads it");

        DocumentTests proposed = documents.list(shop.id()).getFirst();
        assertEquals("Tea shop manual.md", proposed.file());
        assertEquals(List.of("Open the profile and check that it names {{username}}",
                "Open the profile; click Edit and check that the form is shown",
                "Add two boxes of tea and check that the badge counts 2",
                "Pay with an expired card and check that \"Card expired\" is shown"),
                proposed.proposals().stream().map(ProposedTest::request).toList(),
                "what the model says around its list left out, the site's own test, a test proposed twice once, a test of the sign-in "
                        + "and a sign-in written first: Build signs in itself");
        assertEquals("Logging in", proposed.proposals().getFirst().section());

        documents.choose(shop.id(), name, List.of(0, 3));
        ProposedTest toBuild = documents.toBuild(shop.id(), name, 3);
        assertEquals("PayWithAnExpiredCard", toBuild.test());
        assertTrue(toBuild.chosen());
        workbench.library().save(shop.id(), new TestPlan(toBuild.test(), toBuild.request(), URI.create("https://shop.example/"), null, List.of(), false, null,
                List.of(PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("button", "Pay"), null, "Pay")))));
        documents.testSaved(shop.id(), toBuild.test());
        documents.testSaved(shop.id(), toBuild.test());
        documents.testSaved(shop.id(), "AddTea");
        TestSuite suite = workbench.library().suites(shop.id()).stream().filter(one -> one.name().equals(name)).findFirst().orElseThrow();
        assertEquals(List.of("PayWithAnExpiredCard"), suite.tests(), "once, and only what the document proposed");
        assertEquals("From Tea shop manual.md", suite.title());
        assertEquals(new Documents.InQueue(name, "Tea shop manual.md", 2, 2, -1, "", 1, true), documents.queueOf(shop.id(), toBuild.test()).orElseThrow(),
                "the last chosen: none after it, the first not built yet");
        assertEquals(0, documents.nextToBuild(shop.id(), name, toBuild.test()), "none after it: the first not built, before it");
        assertEquals(0, documents.nextToBuild(shop.id(), name, ""));
        assertTrue(documents.queueOf(shop.id(), "AddTea").isEmpty(), "a test no document proposed");
        assertEquals("builtAlready", assertThrows(JTestsException.class, () -> documents.toBuild(shop.id(), name, 3)).said().key().substring(10));
        assertEquals("builtAlready", assertThrows(JTestsException.class, () -> documents.edit(shop.id(), name, 3, "Pay", "")).said().key().substring(10),
                "a proposal built keeps the request it was built from");

        // the user adds the actions the model left out, one per line, and starts it after a test that gets there
        DocumentTests edited = documents.edit(shop.id(), name, 2, "  Open the shop\n\nAdd two boxes of tea  \nclick the basket and check that the badge counts 2\n", "");
        assertEquals("Open the shop; Add two boxes of tea; click the basket and check that the badge counts 2", edited.proposals().get(2).request());
        assertEquals("emptyRequest", assertThrows(JTestsException.class, () -> documents.edit(shop.id(), name, 2, " \n ", "")).said().key().substring(10));
        assertEquals("Type " + BrowserStep.PASSWORD + " in Current password; click Save and check that it is saved",
                documents.edit(shop.id(), name, 2, "Type s3cret-Pa55 in Current password\nclick Save and check that it is saved", "").proposals().get(2).request(),
                "the site's login typed in an edit is kept as its placeholder");
        assertEquals("longRequest", assertThrows(JTestsException.class, () -> documents.edit(shop.id(), name, 2, "x".repeat(1001), "")).said().key().substring(10));
        String asked = "Open the cart; check that it is empty";
        assertEquals("PayWithAnExpiredCard", documents.edit(shop.id(), name, 2, asked, "PayWithAnExpiredCard").proposals().get(2).after());
        assertEquals("PayWithAnExpiredCard", documents.list(shop.id()).getFirst().proposals().get(2).after(), "kept in the workspace");
        assertEquals("noStepsToContinue", assertThrows(JTestsException.class, () -> documents.edit(shop.id(), name, 2, "Pay twice", "NoSuchTest")).said().key().substring(10));
        assertEquals(asked, documents.list(shop.id()).getFirst().proposals().get(2).request(), "an edit refused changes nothing: neither its request nor its start");
        assertEquals("", documents.edit(shop.id(), name, 2, asked, "").proposals().get(2).after(), "the site's first page again");

        // a test named as the document since: its suite cannot be made, and saying so is all
        ProposedTest first = documents.toBuild(shop.id(), name, 0);
        workbench.library().deleteSuite(shop.id(), name);
        workbench.library().save(shop.id(), new TestPlan(name, "Taken", URI.create("https://shop.example/"), null, List.of(), false, null,
                List.of(PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("button", "Pay"), null, "Pay")))));
        workbench.library().save(shop.id(), new TestPlan(first.test(), first.request(), URI.create("https://shop.example/"), null, List.of(), false, null,
                List.of(PlanStep.of(new BrowserStep(StepAction.CLICK, Target.role("button", "Log in"), null, "Log in")))));
        assertEquals(List.of("documents.notInSuite"), documents.testSaved(shop.id(), first.test()).stream().map(said -> said.key()).toList());
    }

    @Test
    void readsATextMarkdownOrAnHtmlPageAndNothingElse() {
        List<Passage> page = sections("guide.html", """
                <html><head><title>Guide</title><script>steal()</script></head><body><nav>Home | Shop</nav>
                <h1>Guide</h1><h2>Paying &amp; refunds</h2><p>Pay with a card.<br>Refunds take 3&nbsp;days.</p>
                <ul><li>Card</li><li>Voucher</li></ul><div hidden>secret</div><p class="overflow-hidden">Kept <input type="hidden" name="t">too</p><p class="x hidden y z" title="see hidden fees">Also kept</p><p data-x='a hidden b' hidden>gone</p></body></html>""");
        assertEquals("Paying & refunds", page.getFirst().heading());
        String all = page.stream().map(Passage::quoted).reduce("", String::concat);
        assertTrue(all.contains("Pay with a card.") && all.contains("Refunds take 3 days.") && all.contains("Voucher") && all.contains("Kept too") && all.contains("Also kept") && !all.contains("gone"), all);
        assertFalse(all.contains("steal") || all.contains("Home | Shop") || all.contains("secret"), all);
        assertEquals("documents.format", assertThrows(JTestsException.class, () -> sections("figures.xlsx", "PK")).said().key());
        assertEquals("documents.olderFormat", assertThrows(JTestsException.class, () -> sections("manual.doc", "\u00D0\u00CF")).said().key());
        assertEquals("documents.unreadable", assertThrows(JTestsException.class, () -> sections("manual.pdf", "%PDF")).said().key());
        assertEquals("documents.empty", assertThrows(JTestsException.class, () -> sections("empty.md", "  \n")).said().key());
        assertEquals("Guide", sections("guide.md", "\uFEFF## Guide\n\nPay with a card.").getFirst().heading(), "a byte order mark is no text");
    }

    private static List<Passage> sections(String fileName, String text) {
        return DocumentText.sections(DocumentText.markdown(fileName, text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void givesTheModelTheSitesMapPagesAPartNamesNeverItsLogin() throws Exception {
        String map = """
                # Site map — https://shop.example

                A tea shop: its teas, a basket, an account. Log in as alice.tester.

                ## Pages

                ### /basket
                - Title: Your basket
                - Buttons and fields: button "Empty the basket", button "Pay"

                ### /contact
                - Title: Write to us
                """;
        List<String> questions = new ArrayList<>();
        LanguageModel roomy = new LanguageModel() {
            @Override
            public String answer(ModelRequest request) {
                questions.add(request.question());
                return "- Add a box of tea to the basket and check that the badge counts 1";
            }

            @Override
            public String describe() { return "scripted"; }

            @Override
            public int maxPageChars() { return 6_000; }
        };
        Documents documents = new Documents(workbench.workspace(), workbench.sites(), workbench.library(), () -> roomy,
                site -> site.equals(shop.id()) ? map : "");
        documents.start(shop.id(), "Tea shop manual.md", MANUAL.getBytes(StandardCharsets.UTF_8));
        waitFor(documents, shop.id());
        String question = String.join("\n", questions);
        assertTrue(question.contains("<<<MAP") && question.contains("A tea shop: its teas") && question.contains("button \"Empty the basket\""), question);
        assertFalse(question.contains("/contact"), "a page the part does not name: " + question);
        assertFalse(question.contains("alice.tester") || question.contains("s3cret-Pa55"), question);
        assertTrue(question.indexOf("MAP>>>") < question.indexOf("The document's part"), "the part last: " + question);
    }

    @Test
    void namesATestByWhatTheUserDoes() {
        assertEquals("Log in with a wrong password", Documents.shortened("Log in with a wrong password and check that an error is shown"));
        assertEquals("Vider le panier", Documents.shortened("Vider le panier et vérifier qu'il est vide"));
        assertEquals("Open the orders", Documents.shortened("Open the orders, then check the last one"));
        assertEquals("Taper un mot et appuyer sur", Documents.shortened("Taper un mot et appuyer sur Entrée. Vérifier que les produits s'affichent."));
        assertEquals("Pay and check out", Documents.shortened("Pay and check out"));
        assertEquals("clicks New report and leaves the", Documents.shortened("User clicks New report and leaves the title blank. The site shows an error."));
        assertEquals("saisit son identifiant et clique sur", Documents.shortened("L'utilisateur saisit son identifiant et clique sur Valider, et vérifier que…"));
    }

    @Test
    void readsTheModelsListTolerantly() {
        assertEquals(List.of("Vider le panier et vérifier qu'il est vide",
                        "Fermer le panier et vérifier qu'il est fermé", "Je vérifie que la page Profil affiche mon nom"),
                ProposalPrompt.read("""
                        <think>Le document parle de connexion.</think>
                        Voici les tests :
                        - **Se connecter avec un mauvais mot de passe et vérifier le message d'erreur**
                        * "Vider le panier et vérifier qu'il est vide"
                        - ok
                        - - Fermer le panier et vérifier qu'il est fermé
                        - Je vérifie que la page Profil affiche mon nom
                        - Je ne peux pas proposer d'autre test
                        - Vider le panier et vérifier qu'il est vide"""));
        assertEquals(List.of(), ProposalPrompt.read("- none"));
        assertEquals(List.of("Click Logout and check that the sign-in page is shown"), ProposalPrompt.read(
                "- Type \"standard_user\" in the username field; click Login and check that Products is shown\n- Log in; click Logout and check that the sign-in page is shown"),
                "Build signs in itself: no test of it, and no sign-in as a first action");
        assertEquals(List.of("Open Settings; type a new password in New password; click Save and check that \"Password changed\" is shown",
                        "Click Sort by; choose Price (low to high) in the sort list and check that the Onesie is first"),
                ProposalPrompt.read("- Open Settings; type a new password in New password; click Save and check that \"Password changed\" is shown\n"
                        + "- Click <Sort by>; choose <Price (low to high)> in <the sort list>; <action>; <last action> and check that the Onesie is first"),
                "a password form that is no sign-in stays; the pattern's placeholders a small model copies are taken off");
        assertEquals(List.of("Cancel the transfer and check that the site says \"Transfer cancelled\"", "Open the bills and check the list"),
                ProposalPrompt.read("- Cancel the transfer and check that the site says \"Transfer cancelled\"\n- \"Open the bills and check the list\""),
                "the closing quote of a message kept; quotes around the whole line taken off");
    }

    @Test
    void readsAProposalKeepingItsValuesItsPasswordChangesAndItsTicksWhole() {
        assertEquals(List.of("Type first_name in Search; type #42 in Order and check that the order is shown"),
                ProposalPrompt.read("- **Type** first_name in Search; type #42 in `Order` and check that the order is shown"),
                "the markup around words taken off, never a value's characters");
        assertEquals(List.of("Open Settings; type a new password in New password; click Save and check that it is saved"),
                ProposalPrompt.read("- Log in; open Settings; type a new password in New password; click Save and check that it is saved"),
                "a plain sign-in first taken off: a password change stays");
        assertEquals(List.of(), ProposalPrompt.read("- Log in with a wrong password; check that an error is shown"),
                "a test of the sign-in itself left out");
        assertEquals(List.of("Click Sign up", "check I agree to the terms", "click Send and check that a mail is sent"),
                ProposalPrompt.actions("Click Sign up; check I agree to the terms; click Send; check that a mail is sent"),
                "ticking a box is an action; only \"check that\" is the expected result of the action before it");
        assertEquals(List.of("Cliquer sur Vider le panier et vérifiez que le panier est vide"),
                ProposalPrompt.actions("Cliquer sur Vider le panier; vérifiez que le panier est vide"));
        String longOne = "Click Products; " + "click Next; ".repeat(40) + "click Last and check that the last page is shown";
        String kept = ProposalPrompt.read("- " + longOne).getFirst();
        assertTrue(kept.length() <= 400 && kept.endsWith("click Next"), "whole actions that fit, none cut in the middle: " + kept);
    }

    @Test
    void splitsARequestIntoItsActionsButNotInsideTheQuotesOfAMessage() {
        assertEquals(List.of("Open the orders", "type Tea in Product", "click Save and check that \"Order saved; thanks\" is shown"),
                ProposalPrompt.actions("Open the orders; type Tea in Product ;click Save and check that \"Order saved; thanks\" is shown"));
        assertEquals(List.of("Ouvrir les commandes", "cliquer sur Enregistrer et vérifier que « Commande ; enregistrée » s’affiche"),
                ProposalPrompt.actions("Ouvrir les commandes ; ; cliquer sur Enregistrer et vérifier que « Commande ; enregistrée » s’affiche"));
        assertEquals(List.of("Open the orders, type Tea and check the list"), ProposalPrompt.actions("Open the orders, type Tea and check the list"),
                "a request written before: one action, as Build takes a line");
        assertEquals(List.of("Click the cart", "click Add to cart and check that the badge shows 2"),
                ProposalPrompt.actions("Click the cart; click Add to cart; check that the badge shows 2;"), "a check alone is the last action's");
        assertEquals(List.of("Cliquer sur Commandes et vérifier que la liste s’affiche"),
                ProposalPrompt.actions("Cliquer sur Commandes ; puis vérifier que la liste s’affiche"));
    }

    @Test
    void readsAVeryLongTagWithoutRunningOutOfStack() {
        String tag = "<div " + "x".repeat(200_000) + " data-y=\"" + "z".repeat(100_000) + "\">Kept</div><p hidden>gone</p>";
        assertEquals("<div " + "x".repeat(200_000) + " data-y=\"" + "z".repeat(100_000) + "\">Kept</div> ", DocumentText.withoutHidden(tag));
    }
}
