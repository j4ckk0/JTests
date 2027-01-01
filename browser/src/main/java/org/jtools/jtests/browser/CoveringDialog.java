package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.AriaRole;

import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * A dialog the site opens over its page — a welcome, a cookies' choice —, which takes every click meant for what is
 * under it. It is closed as a person would, by a button of its own, each one a step for the test to repeat: in a browser
 * that never saw the site, the dialog opens again. Nothing is ever accepted for the user: a dialog that can only be
 * accepted stays.
 */
final class CoveringDialog {

    /** The most dialogs closed one after the other: a site that opens one more each time is left as it is. */
    private static final int MOST = 3;
    private static final double GONE_WAIT_MS = 2_000, POLL_MS = 100;

    /** What closes a dialog, the likelier first: a refusal, then a plain close. */
    private static final List<Pattern> CLOSING = List.of(
            named("refuse|reject|decline|refuser|tout refuser|continuer sans accepter|(?:only )?(?:necessary|essential)"),
            named("close|dismiss|fermer|no,? thanks|non,? merci|not now|maybe later|later|plus tard|skip|passer|ignorer|[x×✕✖]"));
    /** What says a dialog was read: it closes a welcome, but on a dialog about cookies it may accept them. */
    private static final Pattern READ = named("ok|okay|got it|i understand|j['’]ai compris|compris|continue|continuer");
    private static final Pattern CONSENT = Pattern.compile("(?iU)cookie|consent|traceur|privacy|confidentialit|terms|conditions");

    /** The dialog that takes the click meant for the element, or null: found where a click would land. */
    private static final String COVERING = """
            (element) => {
              element.scrollIntoView({ block: 'nearest', inline: 'nearest' });
              const box = element.getBoundingClientRect();
              const hit = document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2);
              if (!hit || hit === element || element.contains(hit) || hit.contains(element) && !hit.matches('dialog')) return null;
              if (element.labels && [...element.labels].some((label) => label.contains(hit))) return null;
              const shown = (one) => { const at = one.getBoundingClientRect(); return at.width > 0 && at.height > 0 && getComputedStyle(one).visibility !== 'hidden'; };
              const dialogs = [...document.querySelectorAll('dialog[open], [role=dialog], [role=alertdialog], [aria-modal=true]')]
                .filter((one) => shown(one) && !one.contains(element));
              // the one hit, else the last opened: what was hit is then the veil drawn behind it
              return dialogs.find((one) => one.contains(hit)) || dialogs[dialogs.length - 1] || null;
            }""";

    /** The buttons of the dialog in view: their name as a person reads it, their label when they have one. */
    private static final String BUTTONS = """
            (dialog) => [...dialog.querySelectorAll('button, [role=button], input[type=button]')].map((button, at) => ({
              at, label: button.getAttribute('aria-label') || '', text: (button.innerText || button.value || '').replace(/\\s+/g, ' ').trim(),
              shown: button.getBoundingClientRect().width > 0 && !button.disabled }))
              .filter((button) => button.shown)""";

    private CoveringDialog() {}

    private static Pattern named(String names) { return Pattern.compile("(?iU)(?:" + names + ")(?!\\p{L}).*"); }

    /** Closes what covers the element, and answers the steps that did: none when nothing does, or nothing may be pressed. */
    static List<BrowserStep> close(Page page, Locator element) {
        List<BrowserStep> steps = new ArrayList<>();
        for (int i = 0; i < MOST; i++) {
            ElementHandle dialog = over(element);
            if (dialog == null) break;
            ElementHandle button = closing(dialog);
            if (button == null) break;
            Target target = targetOf(page, button);
            if (target == null) break;
            try {
                button.click(new ElementHandle.ClickOptions().setTimeout(GONE_WAIT_MS));
            } catch (PlaywrightException notPressed) {
                break;
            }
            steps.add(new BrowserStep(StepAction.CLICK, target, null, "Close the dialog over the page."));
            // it may fade away
            for (double waited = 0; waited < GONE_WAIT_MS && isStillThere(dialog); waited += POLL_MS) page.waitForTimeout(POLL_MS);
        }
        return steps;
    }

    /** Whether a dialog takes the click meant for the element. */
    static boolean covers(Locator element) { return over(element) != null; }

    private static ElementHandle over(Locator element) {
        JSHandle found = element.evaluateHandle(COVERING);
        return found.asElement();
    }

    private static boolean isStillThere(ElementHandle dialog) {
        try {
            return dialog.isVisible();
        } catch (PlaywrightException gone) {
            return false;
        }
    }

    private static ElementHandle closing(ElementHandle dialog) {
        List<?> buttons = (List<?>) dialog.evaluate(BUTTONS);
        List<Pattern> ways = new ArrayList<>(CLOSING);
        if (!CONSENT.matcher(dialog.innerText()).find()) ways.add(READ);
        for (Pattern way : ways) {
            for (Object each : buttons) {
                Map<?, ?> button = (Map<?, ?>) each;
                if (!way.matcher((String) button.get("label")).matches() && !way.matcher((String) button.get("text")).matches()) continue;
                return dialog.querySelectorAll("button, [role=button], input[type=button]").get(((Number) button.get("at")).intValue());
            }
        }
        return null;
    }

    /**
     * What finds that button alone on the page: its label, its text, and its id last, which the site may make up at each
     * load ({@code #close-r7}); null when nothing does, and no test could press it again.
     */
    private static Target targetOf(Page page, ElementHandle button) {
        Target byLabel = alone(page, button, "(e) => e.getAttribute('aria-label')"
                + " ? e.tagName.toLowerCase() + '[aria-label=' + JSON.stringify(e.getAttribute('aria-label')) + ']' : null");
        if (byLabel != null) return byLabel;
        String text = ((String) button.evaluate("(e) => e.innerText || e.value || ''")).replaceAll("\\s+", " ").strip();
        if (!text.isEmpty() && page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(text).setExact(true)).count() == 1) return Target.role("button", text);
        return alone(page, button, "(e) => e.id ? '#' + CSS.escape(e.id) : null");
    }

    /** The target by the selector the script writes for the button; null when it writes none, or one that finds others too. */
    private static Target alone(Page page, ElementHandle button, String script) {
        String css = (String) button.evaluate(script);
        return css != null && page.locator(css).count() == 1 ? Target.of(Target.Kind.CSS, css) : null;
    }
}
