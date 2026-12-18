package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.prompt.PageChanges;
import org.jtools.jtests.core.prompt.SiteMapPrompt;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * Asks the model for the test's next step — or, while one is awaited, the last step's expected result — from the
 * page as it is now, and checks its answer: a step of the closed set, a check when an expected result is asked for,
 * on one element of the page, on the site's origin. An answer refused is asked again with why, {@value #ATTEMPTS}
 * times in all. Under {@link BuildSession}'s lock.
 */
final class StepAsker {

    /** How many times in all a model is asked for one step: an answer that cannot be shown is asked again, with why. */
    static final int ATTEMPTS = 3;
    private static final Logger LOG = Logger.getLogger(StepAsker.class.getName());

    private StepAsker() {}

    /**
     * The verbs of acting on an element, which name none — written without accents, as {@link StepWords} reads words.
     * Not those that are buttons' names too: search, save, send, log out.
     */
    private static final Set<String> ACTING = Set.of("type", "enter", "fill", "click", "press", "tap", "write",
            "saisis", "saisir", "tape", "taper", "ecris", "ecrire", "clique", "cliquer", "remplis", "remplir", "appuie", "appuyer");

    /** The model's answer, checked, and the page's elements it was asked on: what a doubt of the step reads its names in. */
    record Asked(NextStep next, String elements) {}

    /**
     * The model's answer, checked: a step to offer, the request fulfilled, or nothing usable — with the last refusal.
     * With the site's map — {@link SiteMap#NONE} when it has none —, the model is told the part that matters, and a
     * "navigate" to a page a complete map does not know is refused.
     */
    static Asked ask(SiteConnection site, TestDraft draft, LanguageModel model, SiteMap map) throws ModelException, BrowserException {
        Browser browser = site.loggedInBrowser();
        boolean expecting = draft.isExpecting();
        // a check the user asks for says what the site should show: absent now, it may be the defect the test finds
        boolean absentAllowed = expecting ? draft.isCheckAsked() : ChatReader.asksToVerify(draft.goal());
        String refusal = draft.feedback();
        String firstPage = firstPage(draft.plan());
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            Browser.PageSnapshot snapshot = browser.snapshot();
            Browser.PageSnapshot page = new Browser.PageSnapshot(site.scrub(snapshot.url()), site.scrub(snapshot.title()),
                    site.scrub(snapshot.ariaTree()), site.scrub(snapshot.elements()));
            List<BrowserStep> done = PlanStep.statements(draft.steps());
            String changes = draft.pageBefore() == null ? "" : PageChanges.between(draft.pageBefore(), page.ariaTree());
            String answer = model.answer(expecting
                    ? StepPrompt.expectedOf(draft.goal(), done, draft.last().action(), changes, page, refusal, model.maxPageChars())
                    : StepPrompt.next(draft.goal(), !site.testHasNoLogin(), site.scrub(firstPage), done, changes,
                            SiteMapPrompt.section(map, draft.goal(), page.url()),
                            page, refusal, model.maxPageChars()));
            try {
                return new Asked(checked(StepParser.parse(answer, site.origin()), expecting, absentAllowed, browser, page.ariaTree(), done,
                        draft.plan().firstStepNumber(), map, firstPage), page.elements());
            } catch (InvalidStepException invalid) {
                refusal = withThePages(invalid.getMessage(), answer, map);
                String reason = refusal;
                LOG.info(() -> "answer refused: " + reason);
            }
        }
        return new Asked(new NextStep.Refused(refusal), "");
    }

    /**
     * The element a click or a fill acts on, as the chat says it, when it has none of the words asked (a fill's value
     * and {@link #ACTING} aside): "textbox "Product"" for "log out". A small model at times acts on whatever the page
     * offers; the chat says so beside the step, which is kept, since a word in another language would refuse a right
     * step. Empty when it has some of the words, or the request has none to compare.
     */
    static String unnamed(BrowserStep step, String asked, String elements) {
        if (step.action() != StepAction.CLICK && step.action() != StepAction.FILL || step.target() == null) return "";
        List<String> value = step.value() == null ? List.of() : StepWords.words(step.value());
        List<String> words = StepWords.words(asked).stream().filter(word -> !value.contains(word) && !ACTING.contains(word)).toList();
        if (words.isEmpty()) return "";
        Target target = step.target();
        String name = target.text() == null ? "" : target.text();
        String shown = target.describe();
        if (target.kind() == Target.Kind.CSS) {
            String named = nameOf(name, elements);
            if (!named.isEmpty()) shown += " (" + named + ")";
            name = name.replaceAll("[^\\p{L}]+", " ") + " " + named;
        }
        return StepWords.shares(words, StepWords.words(name)) ? "" : shown;
    }

    /**
     * The role and name the page's elements give the element of a CSS selector — {@code textbox "Search"} —; empty when
     * none. Quotes are compared alike: the model writes {@code input[name='q']} for the list's {@code input[name="q"]}.
     */
    private static String nameOf(String selector, String elements) {
        String css = "css=" + selector.replace('\'', '"');
        for (String line : elements.split("\n")) {
            if (!line.replace('\'', '"').contains(css)) continue;
            int at = line.indexOf(" css=");
            return at > 0 ? line.substring(0, at).strip() : "";
        }
        return "";
    }

    /** The address the test starts at, after its login: its start step's, else the site's; empty when it has neither. */
    static String firstPage(TestPlan plan) {
        if (plan.start() != null && plan.start().value() != null) return plan.start().value();
        return plan.url() == null ? "" : plan.url().toString();
    }

    /**
     * A refusal of an address made up — not an address, or none of the site's —, told with the pages the map knows:
     * the next answer is a choice among them rather than another guess.
     */
    static String withThePages(String refusal, String answer, SiteMap map) {
        if (map.isEmpty() || answer == null || !answer.contains("navigate") || refusal.contains("Its pages: ")) return refusal;
        return refusal + " Its pages: " + String.join(", ", map.keys().stream().map(SiteMapPrompt::shown).toList())
                + ". Navigate only to one of them, its address exactly as written — or click the link that leads there.";
    }

    private static NextStep checked(NextStep next, boolean expecting, boolean absentAllowed, Browser browser, String tree, List<BrowserStep> done,
                                    int firstNumber,
                                    SiteMap map, String firstPage) throws InvalidStepException, BrowserException {
        // the parser reads a step or "done": the request fulfilled, which never answers for an expected result
        if (!(next instanceof NextStep.Proposed(BrowserStep step))) {
            if (expecting) throw new InvalidStepException("Propose the check of the step just done, not \"done\".");
            return next;
        }
        if (expecting && !step.action().isCheck()) {
            throw new InvalidStepException("An expected result is a check: expect_visible or expect_text, not " + step.action().jsonName() + ".");
        }
        if (step.action() == StepAction.NAVIGATE && !map.isEmpty() && (step.value().contains("…") || step.value().contains("?..."))) {
            throw new InvalidStepException(step.value() + " is no address: \"…\" is how the map writes the part of a page's address that "
                    + "changes, an id or a query. Click the link that leads to that page instead.");
        }
        // only a map that reached every page says an address is none: one stopped short, or made without the login, knows some;
        // the test's first page is always one
        if (step.action() == StepAction.NAVIGATE && map.complete()) {
            URI root = URI.create(map.origin());
            String key = PageKey.of(root, step.value());
            if (key == null || !map.knows(key) && !key.equals(firstPage.isEmpty() ? null : PageKey.of(root, firstPage))) {
                List<String> known = map.keys().stream().map(SiteMapPrompt::shown).toList();
                throw new InvalidStepException(step.value() + " is not one of the pages JTests found on this site. Its pages: "
                        + String.join(", ", known.subList(0, Math.min(15, known.size()))) + (known.size() > 15 ? "…" : "")
                        + ". Click the link or the button that leads where the step goes instead.");
            }
        }
        if (step.target() != null) {
            int found = browser.count(step.target());
            if (found != 1) {
                // a name the snapshot gives an element, written as its text: that element, by its role
                Target named = byRole(step.target(), tree);
                if (named != null && browser.count(named) == 1) {
                    return new NextStep.Proposed(new BrowserStep(step.action(), named, step.value(), step.caption()));
                }
            }
            if (found == 0 && !step.action().isCheck()) {
                for (int i = 0; i < done.size(); i++) {
                    if (step.target().equals(done.get(i).target())) {
                        throw new InvalidStepException("Step " + (firstNumber + i) + " did that already: its element is gone from the page, "
                                + "which shows it worked. Never repeat a step done: go on with the next part of the request, or answer \"done\".");
                    }
                }
            }
            if (found == 0 && step.action().isCheck() && absentAllowed) return next;
            if (found != 1) {
                throw new InvalidStepException("The target " + step.target().describe() + " finds " + found
                        + " elements on the page; name exactly one element the snapshot shows.");
            }
        }
        return next;
    }

    /** The element the snapshot names as the target's text says — {@code button "Cart, 1 items"} —, by its role; null when none. */
    private static Target byRole(Target target, String tree) {
        if (target.kind() != Target.Kind.TEXT && target.kind() != Target.Kind.LABEL) return null;
        String quoted = "\"" + target.text() + "\"";
        for (String line : tree.split("\n")) {
            String item = line.strip();
            if (item.startsWith("- ")) item = item.substring(2);
            int at = item.indexOf(' ');
            if (at > 0 && item.substring(at + 1).startsWith(quoted)) {
                String role = item.substring(0, at);
                if (StepParser.isAriaRole(role)) return Target.role(role, target.text());
            }
        }
        return null;
    }
}
