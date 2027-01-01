package org.jtools.jtests.browser;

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

import java.util.function.Function;

import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * The words of a link or a button that the page hides, a menu folded to its icons: a model reads them and clicks them,
 * while the browser waits for the words themselves to show until it gives up. The step then acts on the link or the
 * button, which a person sees.
 */
final class FoldedWords {

    /** The place, among the elements listed, of the closest one that holds the words; -1 when none does. */
    private static final String HOLDER = """
            (listed, words) => {
              for (let at = words.parentElement; at; at = at.parentElement) {
                const place = listed.elements.indexOf(at);
                if (place >= 0) return at.matches('a[href], button, [role=button], [role=link], [role=menuitem], [role=tab]') ? place : -1;
              }
              return -1;
            }""";

    private FoldedWords() {}

    /** The step on the link or the button in view whose hidden words it clicks; the step as it was otherwise. */
    static BrowserStep pressed(BrowserStep step, Page page, Function<Target, Locator> locator, Credentials credentials) {
        if (step.action() != StepAction.CLICK) return step;
        Locator words = locator.apply(step.target()).first();
        if (words.isVisible()) return step;
        JSHandle listed = ElementLister.list(page);
        try {
            int place = ((Number) listed.evaluate(HOLDER, words.elementHandle())).intValue();
            if (place < 0) return step;
            // never by its text again: that finds the hidden words
            Target holder = ElementLister.target(listed, place + 1, locator, way -> way.kind() != Target.Kind.TEXT);
            return holder == null || !credentials.scrub(holder.text()).equals(holder.text()) ? step
                    : new BrowserStep(step.action(), holder, step.value(), step.caption());
        } finally {
            listed.dispose();
        }
    }
}
