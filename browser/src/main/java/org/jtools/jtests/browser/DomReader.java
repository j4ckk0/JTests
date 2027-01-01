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

import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import org.jtools.jtests.core.port.Browser.PageDom;

/**
 * Reads a page's DOM through Playwright's connection to the browser — the same the browser's developer tools use —
 * so that nothing is installed in the application, nor added to the browser: a copy of each document is serialised
 * in the page, the live one left as it was. The values typed in fields are written on the copy as attributes (the
 * HTML would otherwise hold only what the server sent), except passwords; scripts, styles and the step highlighter's
 * overlay are left out. Frames of other sites are read too; shadow roots are not (their content is in the ARIA
 * snapshot).
 */
final class DomReader {

    private static final String SERIALISE = """
            () => {
              const copy = document.documentElement.cloneNode(true);
              const live = document.querySelectorAll('input, textarea, select');
              const copied = copy.querySelectorAll('input, textarea, select');
              live.forEach((field, i) => {
                const twin = copied[i];
                if (!twin) return;
                if (field.type === 'password') { twin.removeAttribute('value'); return; }
                if (field.tagName === 'SELECT') {
                  [...twin.options].forEach((option, j) => option.toggleAttribute('selected', field.options[j]?.selected));
                } else if (field.type === 'checkbox' || field.type === 'radio') {
                  twin.toggleAttribute('checked', field.checked);
                } else if (field.tagName === 'TEXTAREA') {
                  twin.textContent = field.value;
                } else if (field.type !== 'file') {
                  twin.setAttribute('value', field.value);
                }
              });
              copy.querySelectorAll('script, style, noscript, template, link[rel=stylesheet], #%s').forEach(node => node.remove());
              copy.querySelectorAll('svg').forEach(svg => svg.replaceChildren());
              return '<!doctype html>\\n' + copy.outerHTML;
            }
            """.formatted(StepHighlighter.OVERLAY_ID);

    private DomReader() {}

    static PageDom read(Page page) {
        List<PageDom.FrameDom> frames = new ArrayList<>();
        for (Frame frame : page.frames()) {
            if (frame.isDetached()) continue;
            try {
                frames.add(new PageDom.FrameDom(frame.url(), String.valueOf(frame.evaluate(SERIALISE))));
            } catch (PlaywrightException gone) {
                // a frame that navigated away while it was read: the next read has its new document
            }
        }
        return new PageDom(page.url(), List.copyOf(frames));
    }
}
