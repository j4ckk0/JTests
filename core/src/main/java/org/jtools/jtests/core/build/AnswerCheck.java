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

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.prompt.SiteMapPrompt;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * Judges a model's answer: a step that can be shown, on one element of the page that takes its action, or the reason
 * it is refused, which the model is told. Made with what stays the same while one request is asked.
 *
 * @param expecting     whether the expected result of the last step is asked for, rather than a step
 * @param absentAllowed whether a check of something the page does not show is taken: it may be the defect to find
 * @param firstNumber   the number of the test's first step
 * @param firstPage     the address the test starts at
 * @param goal          the request, as the person wrote it
 */
record AnswerCheck(Browser browser, boolean expecting, boolean absentAllowed, int firstNumber, SiteMap map, String firstPage, String goal) {

    /** A target that finds no element of the page, or several. */
    static final class NotAlone extends InvalidStepException {
        final transient BrowserStep step;

        private NotAlone(BrowserStep step, int found) {
            super("The target " + step.target().describe() + " finds " + found + " elements on the page; name exactly one element the snapshot shows.");
            this.step = step;
        }
    }

    /** The roles of what a tick or an untick acts on. */
    static final Set<String> TICKABLE = Set.of("checkbox", "radio", "switch", "menuitemcheckbox", "menuitemradio");

    /** The answer, its step on the element the page has for it; refused with why when it cannot be shown. */
    NextStep checked(NextStep next, String tree, List<BrowserStep> done, String currentUrl) throws InvalidStepException, BrowserException {
        // the parser reads a step or "done": the request fulfilled, which never answers for an expected result
        if (!(next instanceof NextStep.Proposed(BrowserStep step))) {
            if (expecting) throw new InvalidStepException("Propose the check of the step just done, not \"done\".");
            return next;
        }
        if (expecting && !step.action().isCheck()) {
            throw new InvalidStepException("An expected result is a check: expect_visible or expect_text, not " + step.action().jsonName() + ".");
        }
        if (!expecting) {
            refuseToStay(step, currentUrl);
            refuseACaptionTaken(step, done);
        }
        if (step.action() == StepAction.NAVIGATE) refuseAnUnknownPage(step);
        refuseToTickAButton(step);
        if (step.target() == null) return next;
        if (step.action().isCheck()) {
            BrowserStep labelled = byItsLabel(step, browser);
            if (labelled != null) return new NextStep.Proposed(labelled);
            BrowserStep cell = TableCell.of(step, tree, browser);
            if (cell != null) return new NextStep.Proposed(cell);
        }
        return onItsElement(step, tree, done);
    }

    /**
     * A navigate that leaves the browser where it is does nothing, unless the request names that page, it is the test's
     * first page, or the request asks the page reloaded: a navigate there is how a step reloads it.
     */
    private void refuseToStay(BrowserStep step, String currentUrl) throws InvalidStepException {
        if (step.action() == StepAction.NAVIGATE && PageAddresses.samePage(step.value(), currentUrl) && !PageAddresses.samePage(step.value(), firstPage)
                && !PageAddresses.namesThePage(goal, step.value()) && !PageAddresses.RELOAD.matcher(goal).find()) {
            throw new InvalidStepException("The browser is on " + step.value() + " already: navigating there changes nothing. Do on this page what "
                    + "the request asks. When nothing on it does, answer {\"action\": \"done\", \"summary\": \"...\"}, the summary saying what the "
                    + "page lacks and what on it comes closest.");
        }
    }

    /** An earlier step's caption, on a step of another kind — a navigate captioned as a click was —, says what it does not do. */
    private static void refuseACaptionTaken(BrowserStep step, List<BrowserStep> done) throws InvalidStepException {
        for (BrowserStep before : done) {
            if (before.caption().strip().equalsIgnoreCase(step.caption().strip()) && before.action() != step.action()) {
                throw new InvalidStepException("An earlier step is captioned \"" + before.caption() + "\" already, and does something else: "
                        + "write this step's own caption, saying what it does (" + step.describe() + ").");
            }
        }
    }

    /**
     * Only a map that reached every page says an address is none, and never of the test's first page, a page a link leads
     * to that was not read, an address that holds the username, which the map leaves out, or one the person wrote.
     */
    private void refuseAnUnknownPage(BrowserStep step) throws InvalidStepException {
        if (!map.isEmpty() && (step.value().contains("…") || step.value().contains("?..."))) {
            throw new InvalidStepException(step.value() + " is no address: \"…\" is how the map writes the part of a page's address that "
                    + "changes, an id or a query. Click the link that leads to that page instead.");
        }
        if (map.complete() && !step.value().contains(BrowserStep.USERNAME) && !PageAddresses.writtenIn(goal, step.value())) {
            URI root = URI.create(map.origin());
            String key = PageKey.of(root, step.value());
            if (key == null || !map.knows(key) && !map.unread().containsKey(key) && !key.equals(firstPage.isEmpty() ? null : PageKey.of(root, firstPage))) {
                List<String> known = map.keys().stream().map(SiteMapPrompt::shown).toList();
                throw new InvalidStepException(step.value() + " is not one of the pages JTests found on this site. Its pages: "
                        + String.join(", ", known.subList(0, Math.min(15, known.size()))) + (known.size() > 15 ? "…" : "")
                        + ". Click the link or the button that leads where the step goes instead.");
            }
        }
    }

    /** "Check that…" read as a tick: a button or a link is no box to tick. */
    private static void refuseToTickAButton(BrowserStep step) throws InvalidStepException {
        if ((step.action() == StepAction.TICK || step.action() == StepAction.UNTICK) && step.target() != null
                && step.target().kind() == Target.Kind.ROLE && !TICKABLE.contains(step.target().role())) {
            throw new InvalidStepException(step.action().jsonName() + " ticks a checkbox, a radio button or a switch, and "
                    + step.target().describe() + " is none. To check what the page shows, answer expect_visible or expect_text.");
        }
    }

    /** The step on the one element its target finds, or that the snapshot gives the name it has. */
    private NextStep onItsElement(BrowserStep step, String tree, List<BrowserStep> done) throws InvalidStepException, BrowserException {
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
            return shown == null ? new NextStep.Proposed(step) : new NextStep.Proposed(shown);
        }
        if (found != 1) {
            throw new NotAlone(step, found);
        }
        FittingAction.check(step.action(), step.target(), browser, ChatReader.opensWithACheck(goal));
        return new NextStep.Proposed(browser.pressed(asTheFieldTakesIt(step, browser, goal)));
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
