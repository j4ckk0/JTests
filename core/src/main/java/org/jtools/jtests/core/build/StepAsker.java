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
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.PageChanges;
import org.jtools.jtests.core.prompt.SiteMapPrompt;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.prompt.Wording;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * Asks the model for the test's next step — or, while one is awaited, the last step's expected result — from the page
 * as it is now, and checks its answer: a step of the closed set, a check when an expected result is asked for, on one
 * element of the page that takes the action ({@link FittingAction}), on the site's origin. An answer refused is asked
 * again with why, {@value #ATTEMPTS} times in all, fewer when the model repeats itself. Under {@link BuildSession}'s lock.
 */
final class StepAsker {

    /** How many times in all a model is asked for one step: an answer that cannot be shown is asked again, with why. */
    static final int ATTEMPTS = 3;
    private static final Logger LOG = Logger.getLogger(StepAsker.class.getName());

    private StepAsker() {}

    /** A target that finds no element of the page, or several. */
    private static final class NotAlone extends InvalidStepException {
        private final transient BrowserStep step;

        private NotAlone(BrowserStep step, int found) {
            super("The target " + step.target().describe() + " finds " + found + " elements on the page; name exactly one element the snapshot shows.");
            this.step = step;
        }
    }

    /**
     * The verbs of acting on an element, which name none — written without accents, as {@link StepWords} reads words.
     * Not those that are buttons' names too: search, save, send, log out.
     */
    static final Set<String> ACTING = Set.of("type", "enter", "fill", "click", "press", "tap", "write",
            "saisis", "saisir", "tape", "taper", "ecris", "ecrire", "clique", "cliquer", "remplis", "remplir", "appuie", "appuyer");

    /**
     * The model's answer, checked, the page's elements it was asked on — what a doubt of the step reads its names in —,
     * and how many times it was asked.
     */
    record Asked(NextStep next, String elements, int tries) {}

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
        Wording wording = wording(draft, model);
        // the step the model was asked to look at again: it can be shown, and is taken when nothing better comes
        Asked lookedAtAgain = null;
        Browser.PageSnapshot page = null;
        ModelRequest askedBefore = null;
        int tries = 0;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            Browser.PageSnapshot snapshot = browser.snapshot();
            Browser.PageSnapshot now = new Browser.PageSnapshot(site.scrub(snapshot.url()), site.scrub(snapshot.title()),
                    site.scrub(snapshot.ariaTree()), site.scrub(snapshot.elements()));
            // a server reads again only what follows the first word that differs: a clock near the start costs the whole page
            if (page == null || !differOnlyInFigures(page, now)) page = now;
            List<BrowserStep> done = PlanStep.statements(draft.steps());
            String changes = draft.pageBefore() == null ? "" : PageChanges.between(draft.pageBefore(), page.ariaTree());
            ModelRequest question = expecting
                    ? StepPrompt.expectedOf(wording, done, draft.last().action(), changes, page, refusal, model.maxTreeAndElementsChars())
                    : StepPrompt.next(wording, !site.testHasNoLogin(), site.scrub(firstPage), done, changes,
                            SiteMapPrompt.section(map, wording.words(), page.url(), model.isSmall()),
                            page, refusal, model.maxTreeAndElementsChars(), draft.awaitsItsCheck());
            // refused twice for the same reason: the same question gets the same answer, and only makes the user wait
            if (question.equals(askedBefore)) break;
            askedBefore = question;
            tries = attempt;
            String answer = model.answer(question);
            try {
                NextStep parsed = StepParser.parse(answer, site.origin());
                if (fillsATranslation(parsed, draft.goal(), wording)) {
                    wording = Wording.of(draft.goal());
                    draft.wording(wording);
                    throw new InvalidStepException("A fill's value is written exactly as the person wrote it: never translate it.");
                }
                NextStep next = FittingAction.typing(
                        ListedElement.named(parsed, page.elements(), page.ariaTree(), draft.goal(), browser, site::scrub),
                        StepParser.valueIn(answer), draft.goal(), browser);
                if (next instanceof NextStep.Proposed(BrowserStep chosen)) next = new NextStep.Proposed(ListChoice.of(chosen, browser, site::scrub));
                if (next instanceof NextStep.Proposed(BrowserStep typed)) next = new NextStep.Proposed(
                        NamedField.inTheirCapitals(NamedField.inTheirWords(typed, draft.goal()), wording.words(), draft.goal(), page.elements()));
                if (next instanceof NextStep.Proposed(BrowserStep typed)) next = new NextStep.Proposed(
                        NamedField.withTheValueGiven(typed, wording.words(), draft.goal(), page.elements()));
                NextStep checked = checked(next, expecting, absentAllowed, browser, page.ariaTree(), done,
                        draft.plan().firstStepNumber(), map, firstPage, page.url(), draft.goal());
                if (lookedAtAgain == null && !expecting && checked instanceof NextStep.Proposed(BrowserStep step)) {
                    String why = SecondLook.at(step, wording.words(), draft.goal(), draft.isGoalBegun(), model.isSmall(), page, firstPage, browser, site::scrub);
                    if (!why.isEmpty()) {
                        lookedAtAgain = new Asked(checked, page.elements(), tries);
                        throw new InvalidStepException(why);
                    }
                }
                return new Asked(checked, page.elements(), tries);
            } catch (InvalidStepException invalid) {
                refusal = withThePages(invalid.getMessage(), answer, map);
                // an element that is not there, or not alone: what the page has of the request's words is told
                if (!expecting && invalid instanceof NotAlone notAlone && !notAlone.step.action().isCheck()) {
                    refusal += SecondLook.told(wording.words(), notAlone.step, page.elements(), browser, site::scrub);
                }
                String reason = refusal;
                LOG.info(() -> "answer refused: " + reason);
            }
        }
        return lookedAtAgain != null ? lookedAtAgain : new Asked(new NextStep.Refused(refusal), "", tries);
    }

    /** Whether two readings of the page are the same but for its figures: a clock, a count of checks made every minute. */
    static boolean differOnlyInFigures(Browser.PageSnapshot one, Browser.PageSnapshot other) {
        return one.url().equals(other.url()) && withoutFigures(one.title()).equals(withoutFigures(other.title()))
                && withoutFigures(one.elements()).equals(withoutFigures(other.elements()))
                && withoutFigures(one.ariaTree()).equals(withoutFigures(other.ariaTree()));
    }

    private static String withoutFigures(String text) { return text.replaceAll("\\d+(?:[.,]\\d+)*", "0"); }

    /**
     * How the model is told the request: in its English for a small model, asked once for a request in French; a larger
     * one reads the French, what matches it found by its English too. Not when that English is no faithful one — it
     * lost a name or a value, or made an order a check or a check an order.
     */
    private static Wording wording(TestDraft draft, LanguageModel model) {
        if (draft.wording() != null) return draft.wording();
        String goal = draft.goal();
        Wording wording = Wording.of(goal);
        if (model.isHelpedByEnglish() && Wording.isToTranslate(goal)) {
            try {
                wording = Wording.translated(goal, model.answer(Wording.translationOf(goal)))
                        .filter(english -> ChatReader.asksToVerify(english.text()) == ChatReader.asksToVerify(goal))
                        .map(english -> model.isSmall() ? english : english.inTheirWords(goal)).orElse(wording);
            } catch (ModelException none) {
                LOG.info(() -> "request told as it is, not translated: " + none.getMessage()); // the step, asked next, says what is wrong
            }
        }
        draft.wording(wording);
        return wording;
    }

    /** Whether a fill types a word of the request's English that the person did not write: "bonjour" typed as "hello". */
    static boolean fillsATranslation(NextStep next, String goal, Wording wording) {
        if (!(next instanceof NextStep.Proposed(BrowserStep step)) || step.action() != StepAction.FILL || step.value() == null) return false;
        String value = step.value().strip().toLowerCase(Locale.ROOT);
        return !value.isEmpty() && wording.text().toLowerCase(Locale.ROOT).contains(value) && !goal.toLowerCase(Locale.ROOT).contains(value);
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
    static String nameOf(String selector, String elements) {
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

    static NextStep checked(NextStep next, boolean expecting, boolean absentAllowed, Browser browser, String tree, List<BrowserStep> done,
                                    int firstNumber, SiteMap map, String firstPage, String currentUrl, String goal)
            throws InvalidStepException, BrowserException {
        // the parser reads a step or "done": the request fulfilled, which never answers for an expected result
        if (!(next instanceof NextStep.Proposed(BrowserStep step))) {
            if (expecting) throw new InvalidStepException("Propose the check of the step just done, not \"done\".");
            return next;
        }
        if (expecting && !step.action().isCheck()) {
            throw new InvalidStepException("An expected result is a check: expect_visible or expect_text, not " + step.action().jsonName() + ".");
        }
        // a navigate that leaves the browser where it is does nothing, unless the request names that page, it is the test's
        // first page, or the request asks the page reloaded — a navigate there is how a step reloads it
        if (!expecting && step.action() == StepAction.NAVIGATE && samePage(step.value(), currentUrl) && !samePage(step.value(), firstPage)
                && !namesThePage(goal, step.value()) && !RELOAD.matcher(goal).find()) {
            throw new InvalidStepException("The browser is on " + step.value() + " already: navigating there changes nothing. Do on this page what "
                    + "the request asks. When nothing on it does, answer {\"action\": \"done\", \"summary\": \"...\"}, the summary saying what the "
                    + "page lacks and what on it comes closest.");
        }
        // an earlier step's caption, on a step of another kind — a navigate captioned as a click was —, says what it does not do
        if (!expecting) {
            for (BrowserStep before : done) {
                if (before.caption().strip().equalsIgnoreCase(step.caption().strip()) && before.action() != step.action()) {
                    throw new InvalidStepException("An earlier step is captioned \"" + before.caption() + "\" already, and does something else: "
                            + "write this step's own caption, saying what it does (" + step.describe() + ").");
                }
            }
        }
        if (step.action() == StepAction.NAVIGATE && !map.isEmpty() && (step.value().contains("…") || step.value().contains("?..."))) {
            throw new InvalidStepException(step.value() + " is no address: \"…\" is how the map writes the part of a page's address that "
                    + "changes, an id or a query. Click the link that leads to that page instead.");
        }
        // only a map that reached every page says an address is none, and never of the test's first page, a page a link leads to
        // that was not read, an address that holds the username, which the map leaves out, or one the person wrote
        if (step.action() == StepAction.NAVIGATE && map.complete() && !step.value().contains(BrowserStep.USERNAME) && !writtenIn(goal, step.value())) {
            URI root = URI.create(map.origin());
            String key = PageKey.of(root, step.value());
            if (key == null || !map.knows(key) && !map.unread().containsKey(key) && !key.equals(firstPage.isEmpty() ? null : PageKey.of(root, firstPage))) {
                List<String> known = map.keys().stream().map(SiteMapPrompt::shown).toList();
                throw new InvalidStepException(step.value() + " is not one of the pages JTests found on this site. Its pages: "
                        + String.join(", ", known.subList(0, Math.min(15, known.size()))) + (known.size() > 15 ? "…" : "")
                        + ". Click the link or the button that leads where the step goes instead.");
            }
        }
        // "check that…" read as a tick: a button or a link is no box to tick
        if ((step.action() == StepAction.TICK || step.action() == StepAction.UNTICK) && step.target() != null
                && step.target().kind() == Target.Kind.ROLE && !TICKABLE.contains(step.target().role())) {
            throw new InvalidStepException(step.action().jsonName() + " ticks a checkbox, a radio button or a switch, and "
                    + step.target().describe() + " is none. To check what the page shows, answer expect_visible or expect_text.");
        }
        if (step.target() != null && step.action().isCheck()) {
            BrowserStep labelled = byItsLabel(step, browser);
            if (labelled != null) return new NextStep.Proposed(labelled);
            BrowserStep cell = TableCell.of(step, tree, browser);
            if (cell != null) return new NextStep.Proposed(cell);
        }
        if (step.target() != null) {
            int found = counted(step.target(), browser);
            if (found != 1) {
                // a name the snapshot gives an element, written as its text: that element, by its role
                Target named = byRole(step.target(), tree);
                if (named != null && browser.count(named) == 1) {
                    FittingAction.check(step.action(), named, browser, ChatReader.opensWithACheck(goal));
                    return new NextStep.Proposed(browser.pressed(asTheFieldTakesIt(new BrowserStep(step.action(), named, step.value(), step.caption()), browser, goal)));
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
            if (found == 0 && step.action().isCheck() && absentAllowed) {
                BrowserStep shown = SnapshotText.found(step, tree, goal, browser);
                return shown == null ? next : new NextStep.Proposed(shown);
            }
            if (found != 1) {
                throw new NotAlone(step, found);
            }
            FittingAction.check(step.action(), step.target(), browser, ChatReader.opensWithACheck(goal));
            return new NextStep.Proposed(browser.pressed(asTheFieldTakesIt(step, browser, goal)));
        }
        return next;
    }

    /** The step, a fill's value written the way its field takes it ({@link FieldValue}): a date field leaves out any other. */
    private static BrowserStep asTheFieldTakesIt(BrowserStep step, Browser browser, String request) throws InvalidStepException, BrowserException {
        if (step.action() != StepAction.FILL) return step;
        String value = FieldValue.of(step.value(), browser.kindOf(step.target()), request);
        return value.equals(step.value()) ? step : new BrowserStep(step.action(), step.target(), value, step.caption());
    }

    /**
     * A check of an element's own accessible name — {@code button "Cart, empty"} expected to contain "Cart, empty", or
     * shown while Playwright finds it by its role no longer, an empty element — is a check of its label, which a
     * screen reader reads and the page does not show as text: the element labelled exactly so, visible, which holds
     * only while the element says that state. Else, its name being what the text checks, the element shown. Null
     * when it is no such check.
     */
    static BrowserStep byItsLabel(BrowserStep step, Browser browser) throws BrowserException {
        Target target = step.target();
        if (target.kind() == Target.Kind.CSS || target.kind() == Target.Kind.TEST_ID) return null;
        boolean ownName = step.action() == StepAction.EXPECT_TEXT && sameWords(step.value(), target.text());
        boolean hiddenByRole = step.action() == StepAction.EXPECT_VISIBLE && target.kind() == Target.Kind.ROLE && browser.count(target) == 0;
        if (!ownName && !hiddenByRole) return null;
        Target labelled = Target.of(Target.Kind.CSS, "[aria-label=\"" + target.text().replace("\\", "\\\\").replace("\"", "\\\"") + "\"]");
        if (browser.count(labelled) == 1) return new BrowserStep(StepAction.EXPECT_VISIBLE, labelled, null, step.caption());
        if (ownName && browser.count(target) == 1) return new BrowserStep(StepAction.EXPECT_VISIBLE, target, null, step.caption());
        return null;
    }

    /** What the browser says when it cannot answer at all, whatever the selector. */
    private static final Pattern GONE = Pattern.compile("(?i)\\bclosed\\b|\\btimeout\\b|\\bcrashed\\b|^Interrupted");

    /** How many elements a target finds; a CSS selector the browser cannot read is the model's mistake, refused as one. */
    static int counted(Target target, Browser browser) throws InvalidStepException, BrowserException {
        try {
            return browser.count(target);
        } catch (BrowserException unreadable) {
            if (target.kind() != Target.Kind.CSS || GONE.matcher(String.valueOf(unreadable.getMessage())).find()) throw unreadable;
            throw new InvalidStepException("The target " + target.describe() + " is no CSS selector the browser can read: "
                    + "name the element by its role, its text or its label, as the snapshot shows it.");
        }
    }

    /** The same words, whatever their case and spaces. */
    private static boolean sameWords(String one, String other) {
        return one != null && other != null && one.strip().replaceAll("\\s+", " ").equalsIgnoreCase(other.strip().replaceAll("\\s+", " "));
    }

    /** A request that asks the page loaded again. */
    static final Pattern RELOAD = Pattern.compile(
            "(?iu)\\b(?:reload|refresh|recharg\\w*|actualis\\w*|rafra[iî]ch\\w*)\\b");

    /** The roles of what a tick or an untick acts on. */
    static final Set<String> TICKABLE = Set.of("checkbox", "radio", "switch", "menuitemcheckbox", "menuitemradio");

    /** Words that name no page of their own: "go back to the page", "aller sur la page". */
    private static final Set<String> NO_PAGE = Set.of("page", "pages", "back", "again", "retour", "revenir",
            "aller", "allez", "open", "ouvrir", "html");

    /**
     * Whether a word of the request, of four letters or more, is in the page's path: "the inventory page",
     * /inventory.html. The host is not read: a shop called Sauce sells "Sauce Labs" things on every page.
     */
    static boolean namesThePage(String request, String address) {
        String path;
        try {
            path = WebAddress.parsed(address, URI::create).getRawPath();
        } catch (IllegalArgumentException unreadable) {
            return false;
        }
        if (path == null) return false;
        path = path.toLowerCase(Locale.ROOT);
        for (String word : request.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.length() >= 4 && !NO_PAGE.contains(word) && path.contains(word)) return true;
        }
        return false;
    }

    /** Whether the request gives that address, whole or by its path alone: "/admin/jobs". The site's front page, "/", is no path given. */
    static boolean writtenIn(String request, String address) {
        String path;
        String site;
        try {
            path = URI.create(address).getRawPath();
            site = String.valueOf(URI.create(address).getRawAuthority());
        } catch (IllegalArgumentException none) {
            return false;
        }
        if (path == null || path.length() < 2) return false;
        String given = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        // the slash that ends an address is no part of it, nor the full stop that ends a sentence
        String asked = request.replaceAll("/(?=[\\s?#\"”».,]|$)", "");
        return Pattern.compile("(?U)(?:^|[\\s\"“«(]|" + Pattern.quote(site) + ")" + Pattern.quote(given) + "(?![\\p{L}\\p{N}_~%/-])").matcher(asked).find();
    }

    /** Whether an address is the page the browser is on: the same, but for a last slash — a fragment may be a route, #/hours. */
    static boolean samePage(String address, String currentUrl) {
        if (address == null || currentUrl == null || currentUrl.isBlank()) return false;
        try {
            URI here = WebAddress.parsed(currentUrl, URI::create);
            return page(WebAddress.parsed(address.strip(), here::resolve)).equals(page(here));
        } catch (IllegalArgumentException notAnAddress) {
            return false;
        }
    }

    private static String page(URI address) {
        String text = address.toString();
        return text.endsWith("/") ? text.substring(0, text.length() - 1) : text;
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
