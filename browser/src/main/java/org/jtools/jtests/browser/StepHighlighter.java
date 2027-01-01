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

import java.util.Map;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

/**
 * Draws Build's or a demo's step in the page the user watches: an orange frame around the element, the rest of the
 * page dimmed, and the step's number and caption beside it; for a step with no element, the caption alone at the top.
 * The caption comes from a model, so it is set as text, never as HTML. Nothing of it takes clicks, and it is removed
 * before the page is read or acted on.
 */
final class StepHighlighter {

    /** The id of the overlay's root: one at a time, removed by {@link #clear}. */
    static final String OVERLAY_ID = "__jtests_guide";

    private static final String DRAW = """
            (el, step) => {
              document.getElementById('%1$s')?.remove();
              const overlay = document.createElement('div');
              overlay.id = '%1$s';
              overlay.setAttribute('aria-hidden', 'true');
              const style = (node, css) => { node.style.cssText = css + ';pointer-events:none;z-index:2147483647;position:fixed'; };
              style(overlay, 'inset:0');
              const label = document.createElement('div');
              label.textContent = step.number + '. ' + step.caption;
              style(label, 'max-width:380px;padding:8px 12px;border-radius:6px;background:#e8590c;color:#fff;'
                  + 'font:600 14px/1.35 system-ui,sans-serif;box-shadow:0 2px 8px rgba(0,0,0,.35)');
              if (el) {
                el.scrollIntoView({ block: 'center', inline: 'center' });
                const r = el.getBoundingClientRect();
                const frame = document.createElement('div');
                style(frame, `left:${r.left - 5}px;top:${r.top - 5}px;width:${r.width + 10}px;height:${r.height + 10}px;`
                    + 'border:3px solid #e8590c;border-radius:6px;box-shadow:0 0 0 9999px rgba(0,0,0,.25)');
                overlay.appendChild(frame);
                const below = r.bottom + 60 < window.innerHeight;
                label.style.left = Math.max(8, Math.min(r.left, window.innerWidth - 400)) + 'px';
                label.style.top = (below ? r.bottom + 12 : Math.max(8, r.top - 56)) + 'px';
              } else {
                label.style.left = '50%%';
                label.style.top = '12px';
                label.style.transform = 'translateX(-50%%)';
              }
              overlay.appendChild(label);
              document.documentElement.appendChild(overlay);
            }
            """.formatted(OVERLAY_ID);

    private static final String CLEAR = "() => document.getElementById('" + OVERLAY_ID + "')?.remove()";

    private StepHighlighter() {}

    /** The step's frame and caption; its caption alone when its element is not on the page — a check of what the site lacks. */
    static void draw(Page page, Locator element, int number, String caption) {
        Map<String, Object> step = Map.of("number", number, "caption", caption);
        // never waited for: Playwright would wait its whole timeout for an element that is not there
        if (element != null && element.count() > 0) element.evaluate(DRAW, step);
        else page.evaluate("step => (" + DRAW + ")(null, step)", step);
    }

    static void clear(Page page) {
        try {
            page.evaluate(CLEAR);
        } catch (PlaywrightException left) {
            // a step may have had the page left just now: its frame went with it
            if (!String.valueOf(left.getMessage()).contains("Execution context was destroyed")) throw left;
        }
    }
}
