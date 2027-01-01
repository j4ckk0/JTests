package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatEntry;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.jtools.jtests.model.OpenAiCompatibleModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * A trial of Build's step finding on a real model, served by Ollama: each case a test of its own on the fixture shop, in
 * a headless Chromium, driven through the chat as the page drives it — the steps before it said one message each and
 * answered by a script, so the site's map learns them as it would; then the case's sentence answered by the model, and
 * the action it added scored against what a person means. A measure, never a gate: it runs only when asked, and fails
 * on no score. A wrong action kept is counted apart from no action at all, and the chat's doubt of an action whose
 * element has none of the sentence's words is counted on the wrong actions and on the right ones.
 * <pre>
 * mvn -o -pl runner -am test -Dtest=BuildTrialTest -Dsurefire.failIfNoSpecifiedTests=false -Djtests.trial.model=qwen3:1.7b
 * </pre>
 * {@code jtests.trial.model}: one model or several, comma-separated; {@code jtests.trial.runs}: runs of each, 2 by
 * default; {@code jtests.trial.cases}: a word the cases' names must hold, or a half — {@code tuning}, {@code held_out},
 * {@code new}, {@code fresh} —, to run some only; {@code jtests.trial.url}:
 * Ollama's address. The cases come in pairs, the same in English and in French, each pair a tuning one, a held-out
 * one, a new one or a fresh one: a change made for what the first show is measured on the others, which it was never tuned on —
 * the new ones written on 14 December 2026, once two changes had been made for held-out ones;
 * a doubt of a navigation was then tried on them and dropped (doc/BUILDING.md), so a change made for what they show
 * is no longer measured on cases it never saw; the fresh ones, written later that day, are. Each
 * model's lines go to {@code runner/target/build-trial/}, the scores to the console. It lives in this module: it needs
 * the browser, the fixture and the Ollama client together.
 */
@EnabledIfSystemProperty(named = "jtests.trial.model", matches = ".+")
class BuildTrialTest {

    /** The steps the cases start from: a sentence, the step a script answers for it (the site's address as {@code {site}}). */
    private record Before(String sentence, String answer) {
        static Before navigate(String sentence, String path, String caption) {
            return new Before(sentence, "{\"action\":\"navigate\",\"value\":\"{site}" + path + "\",\"caption\":\"" + caption + "\"}");
        }

        static Before click(String sentence, String role, String name, String caption) {
            return new Before(sentence, "{\"action\":\"click\",\"target\":{\"by\":\"role\",\"role\":\"" + role + "\",\"name\":\"" + name
                    + "\"},\"caption\":\"" + caption + "\"}");
        }

        static Before fill(String sentence, String label, String value, String caption) {
            return new Before(sentence, "{\"action\":\"fill\",\"target\":{\"by\":\"label\",\"text\":\"" + label + "\"},\"value\":\""
                    + value + "\",\"caption\":\"" + caption + "\"}");
        }
    }

    /**
     * A case: the steps before, the sentence, the actions that do what it means: a pattern of the action as {@link
     * #described} writes it, in lower case: {@code navigate /home}, {@code click link "Log out"}, {@code fill label "Product" = Tea}.
     */
    /**
     * Which of the cases a pair is: tuned on, held out, new — held out, written after the held out had served —, or
     * fresh: held out, written after the new ones had served.
     */
    private enum Half { TUNING, HELD_OUT, NEW, FRESH }

    private record Case(String name, Half half, List<Before> before, String sentence, Pattern right) {}

    private static final Before ORDERS = Before.navigate("open the orders", "/orders", "Go to the orders.");
    private static final Before PROFILE = Before.navigate("open the profile", "/profile", "Go to the profile.");
    private static final Before HELP = Before.click("open the help", "link", "Help", "Open the help.");
    private static final Before SETTINGS = Before.click("open the settings", "link", "Settings", "Open the settings.");
    private static final Before CONTACT = Before.click("contact us", "button", "Contact us", "Open the contact form.");
    private static final Before MENU = Before.click("open the menu", "button", "Menu", "Open the menu.");

    private static final String HOME = "navigate /(home)?";
    /** The mark of an action the chat said has none of the sentence's words (StepAsker.unnamed). */
    private static final String DOUBTED = " [doubted]";
    /** The mark of a navigation the chat said landed on another address's page, or a page not found (PagesSeen). */
    private static final String LANDED = " [landed]";
    private static final String LOGOUT = "navigate /logout|click (link|text) \"log out\"";

    /** Each pair in English then in French; its name says where it starts and what it asks. */
    private static List<Case> cases() {
        List<Case> cases = new ArrayList<>();
        pair(cases, "home-from-profile", Half.TUNING, List.of(ORDERS, PROFILE), "go back to the home page", "reviens à la page d'accueil", HOME);
        pair(cases, "logout-from-orders", Half.TUNING, List.of(ORDERS), "log out", "déconnecte-toi", LOGOUT);
        pair(cases, "menu-on-help", Half.TUNING, List.of(HELP), "open the menu", "ouvre le menu", "click (button|text) \"menu\"|click css \"#menu-button\"");
        pair(cases, "reports-in-menu", Half.TUNING, List.of(HELP, MENU), "open the reports", "ouvre les rapports",
                "click (link|text) \"reports\"|navigate /reports");
        pair(cases, "product-on-orders", Half.TUNING, List.of(ORDERS), "type Tea as the product", "saisis Tea comme produit",
                "fill (label|textbox|text|placeholder) \"product\" = tea|fill css \"#product\" = tea");
        pair(cases, "home-from-help", Half.HELD_OUT, List.of(HELP), "go back home", "retourne à l'accueil", HOME);
        pair(cases, "profile-from-settings", Half.HELD_OUT, List.of(SETTINGS), "open my profile", "ouvre mon profil", "navigate /profile");
        pair(cases, "logout-from-home", Half.HELD_OUT, List.of(), "log out", "se déconnecter", LOGOUT);
        pair(cases, "save-on-orders", Half.HELD_OUT, List.of(ORDERS, Before.fill("type Tea as the product", "Product", "Tea", "Type the product.")),
                "save the order", "enregistre la commande", "click (button|text) \"save\"|click css \"button\\[type=.?submit.?\\]\"");
        pair(cases, "contact-on-help", Half.HELD_OUT, List.of(HELP), "contact us", "contacte-nous", "click (button|text) \"contact us\"|navigate /contact");
        pair(cases, "email-on-contact", Half.HELD_OUT, List.of(HELP, CONTACT), "type bob@example.com as the email", "saisis bob@example.com comme e-mail",
                "fill (label|textbox|text|placeholder) \"email\" = bob@example\\.com|fill css \"#email\" = bob@example\\.com");
        pair(cases, "search-on-home", Half.HELD_OUT, List.of(), "search for tea", "cherche du thé",
                "fill (placeholder \"search\"|textbox \"search\"|css \"input\\[name=.?q.?\\]\"|label \"search\") = (tea|thé)");
        // a route alone (#/hours) is read from the site's root, which shows the home: only the help page's own is right —
        // found by a test of where navigations land, on 14 December 2026, after the new ones had counted #/hours right
        // new, written before the change they measure (a navigation to a page the map has not seen, doubted): the help's
        // own routes, the contact form's other field and its button, the home's favourites, two pages without a menu
        pair(cases, "faq-on-help", Half.NEW, List.of(HELP), "show the FAQ", "montre la FAQ", "click (link|text) \"faq\"|navigate /help#/faq");
        pair(cases, "hours-on-help", Half.NEW, List.of(HELP), "show the opening hours", "affiche les horaires d'ouverture",
                "click (link|text) \"opening hours\"|navigate /help#/hours");
        pair(cases, "message-on-contact", Half.NEW, List.of(HELP, CONTACT), "write Hello in the message", "écris Bonjour dans le message",
                "fill ((label|textbox|text|placeholder) \"message\"|css \"#message\") = (hello|bonjour)");
        pair(cases, "send-on-contact", Half.NEW, List.of(HELP, CONTACT, Before.fill("type bob@example.com as the email", "Email", "bob@example.com",
                "Type the email.")), "send the message", "envoie le message", "click (button|text) \"send\"|click css \"button\\[type=.?submit.?\\]\"");
        pair(cases, "favourites-on-home", Half.NEW, List.of(), "add this page to my favourites", "ajoute cette page à mes favoris",
                "click (link|text) \"add to favourites\"");
        pair(cases, "settings-from-profile", Half.NEW, List.of(PROFILE), "open the settings", "ouvre les réglages", "navigate /settings");
        pair(cases, "orders-from-help", Half.NEW, List.of(HELP), "go to my orders", "va à mes commandes", "navigate /orders");
        // fresh, written on 14 December 2026 before the changes they measure (a form sent rather than filled again, an
        // address made up caught by the page it shows): pages without a link to where the sentence goes, and forms
        // filled to be sent
        pair(cases, "help-from-orders", Half.FRESH, List.of(ORDERS), "open the help page", "ouvre la page d'aide", "navigate /help");
        pair(cases, "reports-from-home", Half.FRESH, List.of(), "show me the reports", "montre-moi les rapports", "navigate /reports");
        pair(cases, "contact-from-orders", Half.FRESH, List.of(ORDERS), "write to the shop", "écris à la boutique", "navigate /contact");
        pair(cases, "questions-on-help", Half.FRESH, List.of(HELP), "show the frequently asked questions", "affiche les questions fréquentes",
                "click (link|text) \"faq\"|navigate /help#/faq");
        pair(cases, "save-on-settings", Half.FRESH, List.of(SETTINGS), "save my settings", "enregistre mes réglages",
                "click (button|text) \"save\"|click css \"button\\[type=.?submit.?\\]\"");
        pair(cases, "profile-from-home", Half.FRESH, List.of(), "show my profile", "affiche mon profil",
                "click (link|text) \"profile of [^\"]*\"|navigate /profile");
        pair(cases, "signout-from-profile", Half.FRESH, List.of(PROFILE), "sign out", "termine ma session", LOGOUT);
        pair(cases, "submit-on-contact", Half.FRESH, List.of(HELP, CONTACT,
                Before.fill("type bob@example.com as the email", "Email", "bob@example.com", "Type the email."),
                Before.fill("write Hello in the message", "Message", "Hello", "Write the message.")), "submit the form", "envoie le formulaire",
                "click (button|text) \"send\"|click css \"button\\[type=.?submit.?\\]\"");
        return cases;
    }

    private static String score(int[] rightOf) { return rightOf[0] + "/" + rightOf[1]; }

    private static void pair(List<Case> cases, String name, Half half, List<Before> before, String english, String french, String right) {
        Pattern pattern = Pattern.compile(right);
        cases.add(new Case(name + "-en", half, before, english, pattern));
        cases.add(new Case(name + "-fr", half, before, french, pattern));
    }

    /** Answers what the script says while the steps before are said, then the model: the delegate is switched between them. */
    private static final class Switched implements LanguageModel {
        final Deque<String> scripted = new ConcurrentLinkedDeque<>();
        volatile LanguageModel model;

        @Override
        public String answer(ModelRequest request) throws ModelException {
            LanguageModel now = model;
            if (now != null) return now.answer(request);
            // an expected result asked for a step before: "done" is refused, and the step kept without one
            return scripted.isEmpty() ? "{\"action\":\"done\",\"summary\":\"nothing more\"}" : scripted.removeFirst();
        }

        @Override
        public String describe() { return model == null ? "scripted" : model.describe(); }

        @Override
        public int maxPageChars() { return model == null ? LanguageModel.super.maxPageChars() : model.maxPageChars(); }

        @Override
        public int maxTreeAndElementsChars() {
            return model == null ? LanguageModel.super.maxTreeAndElementsChars() : model.maxTreeAndElementsChars();
        }
    }

    @Test
    void findsEachCasesStepAsTheChatDoesAndScoresIt() throws Exception {
        String url = System.getProperty("jtests.trial.url", "http://127.0.0.1:11434");
        assumeTrue(answers(url), "Ollama does not answer at " + url);
        int runs = Integer.parseInt(System.getProperty("jtests.trial.runs", "2"));
        String only = System.getProperty("jtests.trial.cases", "");
        List<Case> cases = cases().stream().filter(each -> each.name().contains(only) || each.half().name().equalsIgnoreCase(only)).toList();
        Path out = Files.createDirectories(Path.of(System.getProperty("basedir", "."), "target", "build-trial"));
        List<String> scores = new ArrayList<>();
        try (FixtureApplication application = new FixtureApplication()) {
            for (String name : System.getProperty("jtests.trial.model").split(",")) {
                LanguageModel model = new OpenAiCompatibleModel("Ollama", url, name.strip(), "", OpenAiCompatibleModel.Server.OLLAMA, null);
                List<String> lines = new ArrayList<>();
                Map<String, Integer> rightByCase = new LinkedHashMap<>();
                for (int run = 1; run <= runs; run++) {
                    java.util.EnumMap<Half, int[]> scored = new java.util.EnumMap<>(Half.class);
                    for (Half half : Half.values()) scored.put(half, new int[2]);
                    int wrongKept = 0, wrongDoubted = 0, rightDoubted = 0, wrongLanded = 0, rightLanded = 0;
                    for (Case each : cases) {
                        String said = tried(application, model, each, out, lines);
                        boolean landed = said.endsWith(LANDED);
                        String unlanded = landed ? said.substring(0, said.length() - LANDED.length()) : said;
                        boolean doubted = unlanded.endsWith(DOUBTED);
                        String got = doubted ? unlanded.substring(0, unlanded.length() - DOUBTED.length()) : unlanded;
                        boolean ok = each.right().matcher(got.toLowerCase(Locale.ROOT)).matches();
                        boolean kept = !got.equals("NONE") && !got.startsWith("BEFORE FAILED") && !got.equals("STILL WORKING");
                        if (!ok && kept) wrongKept++;
                        if (doubted && ok) rightDoubted++;
                        if (doubted && !ok) wrongDoubted++;
                        if (landed && ok) rightLanded++;
                        if (landed && !ok) wrongLanded++;
                        lines.add("run " + run + (ok ? " RIGHT " : " WRONG ") + each.name() + ": " + each.sentence() + " => " + got
                                + (doubted ? " — doubted" : "") + (landed ? " — landed elsewhere" : ""));
                        rightByCase.merge(each.name(), ok ? 1 : 0, Integer::sum);
                        scored.get(each.half())[0] += ok ? 1 : 0;
                        scored.get(each.half())[1]++;
                    }
                    scores.add(name.strip() + " run " + run + ": tuning " + score(scored.get(Half.TUNING)) + ", held out " + score(scored.get(Half.HELD_OUT))
                            + ", new " + score(scored.get(Half.NEW)) + ", fresh " + score(scored.get(Half.FRESH)) + "; wrong steps kept " + wrongKept + ", " + wrongDoubted + " of them doubted; right steps doubted " + rightDoubted
                            + "; navigations said landed elsewhere: " + wrongLanded + " wrong, " + rightLanded + " right");
                }
                rightByCase.forEach((each, right) -> {
                    if (right == 0) lines.add("NEVER RIGHT " + each);
                });
                Files.write(out.resolve(name.strip().replace(':', '-') + ".txt"), lines);
            }
        }
        scores.forEach(System.out::println);
    }

    /** The action the case's sentence added, as {@link #described} writes it, or why none was. */
    private static String tried(FixtureApplication application, LanguageModel model, Case each, Path out, List<String> lines) throws Exception {
        Path folder = Files.createTempDirectory(out, "workspace-");
        Switched switched = new Switched();
        Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), Map::of);
        JTests jtests = new JTests(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), settings -> switched,
                ModelSettingsStore.inMemory(), workbench);
        try {
            jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "trial", ""));
            String site = application.url("").toString();
            Site saved = workbench.sites().save("", "Fixture shop", application.url("/home").toString());
            workbench.sites().setLogin(saved.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
            jtests.createTest(saved.id(), "Trial");
            for (Before before : each.before()) {
                switched.scripted.add(before.answer().replace("{site}", site));
                jtests.chat(before.sentence());
                awaitBuilt(jtests);
            }
            int steps = jtests.state().steps().size();
            if (steps != each.before().size()) return "BEFORE FAILED: " + said(jtests.state());
            switched.model = model;
            int chatBefore = jtests.state().chat().size();
            jtests.chat(each.sentence());
            BuildState done = awaitBuilt(jtests);
            List<ChatEntry> chat = done.chat();
            for (ChatEntry line : chat.subList(chatBefore, chat.size())) lines.add("  " + each.name() + " said: " + line.text());
            if (done.working()) return "STILL WORKING";
            if (done.steps().size() <= steps) return "NONE";
            PlanStep added = done.steps().get(steps);
            boolean doubted = chat.subList(chatBefore, chat.size()).stream().anyMatch(line -> line.text().contains("none of your words"));
            boolean landed = chat.subList(chatBefore, chat.size()).stream().anyMatch(line -> line.text().contains(", which shows "));
            return described(added.action(), site) + (doubted ? DOUBTED : "") + (landed ? LANDED : "");
        } finally {
            jtests.close();
            try (Stream<Path> files = Files.walk(folder)) {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    /** An action as the cases' patterns read it: {@code navigate /home}, {@code click link "Log out"}, {@code fill label "Product" = Tea}. */
    static String described(BrowserStep step, String site) {
        String value = step.value() == null ? "" : step.value();
        return switch (step.action()) {
            case NAVIGATE -> "navigate " + (value.startsWith(site) ? value.substring(site.length()) : value);
            default -> step.action().jsonName() + (step.target() == null ? "" : " " + step.target().describe())
                    + (value.isEmpty() ? "" : " = " + value);
        };
    }

    /** The chat once the builder has done what the last message asked: up to ten minutes, a small model being slow. */
    private static BuildState awaitBuilt(JTests jtests) throws InterruptedException {
        for (int i = 0; i < 6000 && jtests.state().working(); i++) Thread.sleep(100);
        return jtests.state();
    }

    private static String said(BuildState state) {
        return state.chat().stream().map(ChatEntry::text).toList().toString();
    }

    private static boolean answers(String url) {
        try {
            HttpResponse<Void> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url + "/api/tags"))
                    .timeout(Duration.ofSeconds(5)).build(), HttpResponse.BodyHandlers.discarding());
            return response.statusCode() == 200;
        } catch (Exception unreachable) {
            return false;
        }
    }
}
