package org.jtools.jtests.core.guide;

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

import java.util.List;
import java.util.logging.Logger;

import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.PlanStep;
import org.jtools.jtests.core.step.StepParser;

/**
 * Asks the model for the guide's next step — or, while one is awaited, the last step's expected result — from the
 * page as it is now, and checks its answer: a step of the closed set, a check when an expected result is asked for,
 * on one element of the page, on the site's origin. An answer refused is asked again with why, {@value #ATTEMPTS}
 * times in all. Under {@link GuideSession}'s lock.
 */
final class StepAsker {

    /** How many times in all a model is asked for one step: an answer that cannot be shown is asked again, with why. */
    static final int ATTEMPTS = 3;
    private static final Logger LOG = Logger.getLogger(StepAsker.class.getName());

    /** What the model answered, checked: a step to offer, the guide finished, or nothing usable — with the last refusal. */
    sealed interface Answer {
        record Step(GuideStep step) implements Answer {}

        record Finished(String summary) implements Answer {}

        record Refused(String lastRefusal) implements Answer {}
    }

    private StepAsker() {}

    static Answer ask(SiteConnection site, Guide guide, LanguageModel model) throws ModelException, BrowserException {
        GuidedBrowser browser = site.loggedInBrowser();
        boolean expecting = guide.isExpecting();
        String refusal = guide.feedback();
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            GuidedBrowser.PageSnapshot snapshot = browser.snapshot();
            GuidedBrowser.PageSnapshot page = new GuidedBrowser.PageSnapshot(site.scrub(snapshot.url()), site.scrub(snapshot.title()),
                    site.scrub(snapshot.ariaTree()));
            List<GuideStep> done = PlanStep.statements(guide.steps());
            String answer = model.answer(expecting
                    ? StepPrompt.expectedOf(guide.request(), done, guide.last().action(), page, refusal, model.maxPageChars())
                    : StepPrompt.next(guide.request(), done, page, refusal, model.maxPageChars()));
            try {
                return checked(StepParser.parse(answer, site.origin()), expecting, browser);
            } catch (InvalidStepException invalid) {
                refusal = invalid.getMessage();
                String reason = refusal;
                LOG.info(() -> "answer refused: " + reason);
            }
        }
        return new Answer.Refused(refusal);
    }

    private static Answer checked(NextStep next, boolean expecting, GuidedBrowser browser) throws InvalidStepException, BrowserException {
        if (next instanceof NextStep.Finished(String summary)) {
            if (expecting) throw new InvalidStepException("Propose the check of the step just done, not \"done\".");
            return new Answer.Finished(summary);
        }
        GuideStep step = ((NextStep.Proposed) next).step();
        if (expecting && !step.action().isCheck()) {
            throw new InvalidStepException("An expected result is a check: expect_visible or expect_text, not " + step.action().jsonName() + ".");
        }
        if (step.target() != null) {
            int found = browser.count(step.target());
            if (found != 1) {
                throw new InvalidStepException("The target " + step.target().describe() + " finds " + found
                        + " elements on the page; name exactly one element the snapshot shows.");
            }
        }
        return new Answer.Step(step);
    }
}
