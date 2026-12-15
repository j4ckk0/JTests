package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import com.microsoft.playwright.Page;

/**
 * The elements of the page a step can act on — links, buttons, fields, lists, boxes, tabs —, one per line, as the
 * model reads them: its role and name, a CSS selector that finds it alone when the page gives it one (an id, a test
 * id, a name), and, when several share its name (six "Add to cart"), the item it belongs to. An accessibility tree
 * alone cannot tell those apart. What a field holds is never listed: a field may hold the password.
 */
final class ElementLister {

    /** The most elements listed: a page with more lists its first ones. */
    static final int MAX_ELEMENTS = 200;

    private static final String SCRIPT = """
            (max) => {
              const selector = 'a[href], button, input:not([type=hidden]), select, textarea, [role=button], [role=link], '
                + '[role=checkbox], [role=radio], [role=tab], [role=menuitem], [role=option], [role=switch], [contenteditable=true]';
              const visible = (e) => {
                const box = e.getBoundingClientRect();
                const style = getComputedStyle(e);
                return box.width > 0 && box.height > 0 && style.visibility !== 'hidden' && style.display !== 'none';
              };
              const tidy = (text) => (text || '').replace(/\\s+/g, ' ').trim().slice(0, 80);
              // a field is named by its label, never by what it holds: the name stays as text is typed
              const nameOf = (e) => {
                const shown = e.tagName === 'INPUT' && ['submit', 'button', 'reset'].includes(e.type) ? e.value : '';
                const label = e.labels && e.labels.length ? e.labels[0].innerText : '';
                return tidy(e.getAttribute('aria-label') || label || (['INPUT', 'SELECT', 'TEXTAREA'].includes(e.tagName) || e.isContentEditable ? '' : e.innerText) || shown
                  || e.getAttribute('placeholder') || e.getAttribute('title') || e.getAttribute('alt') || '');
              };
              const alone = (css) => { try { return document.querySelectorAll(css).length === 1; } catch (bad) { return false; } };
              const cssOf = (e) => {
                const tag = e.tagName.toLowerCase();
                if (e.id && alone('#' + CSS.escape(e.id))) return '#' + CSS.escape(e.id);
                for (const attribute of ['data-test', 'data-testid', 'data-test-id', 'data-qa', 'name']) {
                  const value = e.getAttribute(attribute);
                  if (!value) continue;
                  const css = tag + '[' + attribute + '="' + value.replace(/"/g, '\\\\"') + '"]';
                  if (alone(css)) return css;
                }
                return null;
              };
              const roleOf = (e) => {
                if (e.getAttribute('role')) return e.getAttribute('role');
                switch (e.tagName) {
                  case 'A': return 'link';
                  case 'BUTTON': return 'button';
                  case 'SELECT': return 'combobox';
                  case 'TEXTAREA': return 'textbox';
                  case 'INPUT': return ({checkbox: 'checkbox', radio: 'radio', submit: 'button', button: 'button', reset: 'button'})[e.type] || 'textbox';
                  default: return 'element';
                }
              };
              const elements = [...document.querySelectorAll(selector)].filter(visible).slice(0, max);
              const named = elements.map(nameOf);
              const sameName = (e, name) => elements.filter((other, i) => named[i] === name && e.contains(other)).length;
              // the item an element belongs to: the largest block around it that holds no other element of its name
              const itemOf = (e, name) => {
                let item = null;
                for (let block = e.parentElement; block && block !== document.body; block = block.parentElement) {
                  if (sameName(block, name) > 1) break;
                  item = block;
                }
                if (!item) return '';
                return tidy((item.innerText || '').split('\\n').map((line) => line.trim()).find((line) => line && line !== name));
              };
              return elements.map((e, i) => {
                const name = named[i];
                const css = cssOf(e);
                let line = '- ' + roleOf(e) + ' "' + name + '"';
                if (css) line += ' css=' + css;
                if (named.filter((other) => other === name).length > 1) {
                  const item = itemOf(e, name);
                  if (item) line += ' (of "' + item + '")';
                }
                return line;
              }).join('\\n');
            }""";

    private ElementLister() {}

    /** The page's elements a step can act on, one per line; empty when the page has none. */
    static String list(Page page) {
        Object listed = page.evaluate(SCRIPT, MAX_ELEMENTS);
        return listed == null ? "" : listed.toString();
    }
}
