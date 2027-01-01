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

import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

import org.jtools.jtests.core.build.chat.ChatReader;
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
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepParser;

/**
 * Asks the model for the test's next step — or, while one is awaited, the last step's expected result — from the page
 * as it is now, and has its answer checked ({@link AnswerCheck}). An answer refused is asked
 * again with why, {@value #ATTEMPTS} times in all, fewer when the model repeats itself. Under {@link BuildSession}'s lock.
 */
final class StepAsker {

    /** How many times in all a model is asked for one step: an answer that cannot be shown is asked again, with why. */
    static final int ATTEMPTS = 3;
    private static final Logger LOG = Logger.getLogger(StepAsker.class.getName());

    private StepAsker() {}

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
        AnswerCheck check = new AnswerCheck(browser, expecting, absentAllowed, draft.plan().firstStepNumber(), map, firstPage, draft.goal());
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
                NextStep checked = check.checked(next, page.ariaTree(), done, page.url());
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
                if (!expecting && invalid instanceof AnswerCheck.NotAlone notAlone && !notAlone.step.action().isCheck()) {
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

}
