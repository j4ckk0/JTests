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

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.BoundingBox;

/**
 * A pointer drawn in the page for a demo: it glides from where it was to the element a step acts on, and shows a
 * ripple where it clicks, so that a person watching sees where each step happens. It is drawn, not the real mouse:
 * Playwright acts in the page without it. It stays where it stopped, across pages.
 */
final class DemoPointer {

    /** How long the pointer takes to reach an element. */
    static final int GLIDE_MS = 600;
    /** How long a click's ripple shows. */
    static final int RIPPLE_MS = 450;

    private static final String ID = "__jtests_pointer";

    private static final String DRAW = """
            ([id, fromX, fromY, toX, toY, glideMs]) => {
              let pointer = document.getElementById(id);
              if (!pointer) {
                pointer = document.createElement('div');
                pointer.id = id;
                pointer.setAttribute('aria-hidden', 'true');
                pointer.innerHTML = '<svg width="28" height="28" viewBox="0 0 28 28"><path d="M3 2 L3 22 L9 16 L13 25 L17 23 L13 14 L21 14 Z" '
                  + 'fill="#fff" stroke="#111" stroke-width="1.6" stroke-linejoin="round"/></svg>';
                pointer.style.cssText = 'position:fixed;z-index:2147483647;pointer-events:none;width:28px;height:28px;'
                  + 'filter:drop-shadow(0 2px 3px rgba(0,0,0,.45))';
                document.documentElement.appendChild(pointer);
              }
              pointer.style.transition = 'none';
              pointer.style.left = fromX + 'px';
              pointer.style.top = fromY + 'px';
              pointer.getBoundingClientRect();
              pointer.style.transition = `left ${glideMs}ms ease-in-out, top ${glideMs}ms ease-in-out`;
              pointer.style.left = toX + 'px';
              pointer.style.top = toY + 'px';
            }""";

    private static final String RIPPLE = """
            ([x, y, ms]) => {
              const ripple = document.createElement('div');
              ripple.setAttribute('aria-hidden', 'true');
              ripple.style.cssText = `position:fixed;z-index:2147483646;pointer-events:none;left:${x - 6}px;top:${y - 6}px;`
                + 'width:12px;height:12px;border-radius:50%;border:3px solid #e8590c;'
                + `transition:transform ${ms}ms ease-out, opacity ${ms}ms ease-out`;
              document.documentElement.appendChild(ripple);
              ripple.getBoundingClientRect();
              ripple.style.transform = 'scale(4)';
              ripple.style.opacity = '0';
              setTimeout(() => ripple.remove(), ms + 50);
            }""";

    private double x = -1;
    private double y = -1;

    /** Glides the pointer to the element's middle, the element scrolled into view first, and waits for it to arrive. */
    void glideTo(Page page, Locator element) {
        element.scrollIntoViewIfNeeded();
        BoundingBox box = element.boundingBox();
        if (box == null) return;
        double toX = box.x + box.width / 2;
        double toY = box.y + box.height / 2;
        if (x < 0) {
            x = page.viewportSize() == null ? toX : page.viewportSize().width / 2.0;
            y = 12;
        }
        page.evaluate(DRAW, new Object[] {ID, x, y, toX, toY, GLIDE_MS});
        page.waitForTimeout(GLIDE_MS + 100);
        x = toX;
        y = toY;
    }

    /** A ripple where the pointer is: a click, seen. */
    void ripple(Page page) {
        if (x < 0) return;
        page.evaluate(RIPPLE, new Object[] {x, y, RIPPLE_MS});
        page.waitForTimeout(RIPPLE_MS / 2.0);
    }
}
