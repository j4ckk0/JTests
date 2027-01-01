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

import java.util.List;
import java.util.function.Function;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * A checkbox or a radio button the page makes invisible — no size, a pixel — to draw its own in its label: a person
 * presses the label, while the browser waits for the box itself until it gives up. The step then acts on the label.
 */
final class StyledBox {

    /** How long the box is tried first: one that can be pressed is, at once. */
    private static final double TRIED_MS = 1_000;

    /** The label to press for the box: its own, in view; else the one written just after it, which a script ties to it. */
    private static final String LABEL = """
            (box) => {
              const shown = (one) => { const at = one.getBoundingClientRect(); return at.width > 1 && at.height > 1 && getComputedStyle(one).visibility !== 'hidden'; };
              const own = [...box.labels].find(shown);
              if (own) return own;
              // never one that only lies over it: it may be another box's
              const next = box.nextElementSibling;
              return next && next.tagName === 'LABEL' && shown(next) && !next.htmlFor && (!next.control || next.control === box) ? next : null;
            }""";

    /** The selectors that may find that label, what says it best first; its place under a block with an id last. */
    private static final String WAYS = """
            (label) => {
              const quoted = (text) => JSON.stringify(text), ways = [], box = label.control;
              const text = (label.innerText || '').replace(/\\s+/g, ' ').trim();
              if (label.htmlFor) ways.push('label[for=' + quoted(label.htmlFor) + ']');
              if (box && box.name) ways.push('label:has(input[name=' + quoted(box.name) + '])');
              if (text) ways.push('label:has-text(' + quoted(text) + ')');
              const path = [];
              for (let at = label; at && at !== document.body; at = at.parentElement) {
                if (at !== label && at.id) { path.unshift('#' + CSS.escape(at.id)); break; }
                const alike = at.parentElement ? [...at.parentElement.children].filter((other) => other.tagName === at.tagName) : [at];
                path.unshift(at.tagName.toLowerCase() + (alike.length > 1 ? ':nth-of-type(' + (alike.indexOf(at) + 1) + ')' : ''));
              }
              return [...ways, path.join(' > ')];
            }""";

    private StyledBox() {}

    /** The step on the box's label when the box cannot be pressed and a label can; the step as it was otherwise. */
    static BrowserStep pressed(BrowserStep step, Function<Target, Locator> locator, Credentials credentials) {
        if (step.action() != StepAction.CLICK && step.action() != StepAction.TICK && step.action() != StepAction.UNTICK) return step;
        Locator box = locator.apply(step.target()).first();
        if (!(Boolean) box.evaluate("(e) => e.matches('input[type=checkbox], input[type=radio]')")) return step;
        try {
            box.click(new Locator.ClickOptions().setTrial(true).setTimeout(TRIED_MS));
            return step;
        } catch (PlaywrightException notPressed) {
            // what is drawn in its place is looked for
        }
        ElementHandle label = box.evaluateHandle(LABEL).asElement();
        if (label == null) return step;
        StepAction action = step.action();
        // a label tied by a script alone has no state the browser reads: pressed, unless the box is as asked already
        if (action != StepAction.CLICK && !(Boolean) label.evaluate("(label) => !!label.control")) {
            if (box.isChecked() == (action == StepAction.TICK)) return step;
            action = StepAction.CLICK;
        }
        for (Object way : (List<?>) label.evaluate(WAYS)) {
            Target target = Target.of(Target.Kind.CSS, credentials.scrub((String) way));
            try {
                Locator found = locator.apply(target);
                if (found.count() == 1 && (Boolean) label.evaluate("(label, found) => label === found", found.elementHandle())) {
                    return new BrowserStep(action, target, step.value(), step.caption());
                }
            } catch (PlaywrightException unreadable) {
                // a way this page's texts make unreadable: the next one
            }
        }
        return step;
    }
}
