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
import java.util.function.Function;
import java.util.function.Predicate;

import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;

import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * The elements of the page a step can act on — links, buttons, fields, lists, boxes, tabs —, one per line, as the
 * model reads them: its role and name, a CSS selector that finds it alone when the page gives it one (an id, a test
 * id, a name), and, when several share its name (six "Add to cart"), the item it belongs to. An accessibility tree
 * alone cannot tell those apart. What a field holds is never listed: a field may hold the password.
 *
 * <p>An element listed is also found again by its place in the list ({@link #target}): the name a page shows is not
 * always the one Playwright finds it by — capitals a style sheet writes, an icon's character —, and several may share it.
 */
final class ElementLister {

    /** The most elements listed: a page with more lists its first ones. */
    static final int MAX_ELEMENTS = 200;

    private static final String ACTED_ON = "a[href], button, input:not([type=hidden]), select, textarea, [role=button], [role=link], "
            + "[role=checkbox], [role=radio], [role=tab], [role=menuitem], [role=option], [role=switch], [contenteditable=true]";
    /** What the site's map reads of a page: what is acted on, what opens a menu, what heads it. */
    private static final String MAPPED = ACTED_ON + ", " + PageOutliner.LINKS + ", " + PageOutliner.OPENERS + ", " + PageOutliner.FIELDS + ", " + PageOutliner.HEADINGS;
    /** The most elements looked through for one the map names: a page's links are in its map up to its 300th. */
    private static final int MAX_MAPPED = 1000;

    private static final String SCRIPT = """
            ({max, selector}) => {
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
              // an id with a figure or of a library that draws them by chance is often another at the next visit
              const madeUp = (id) => /[0-9:«]/.test(id) || /^(mantine|radix|headlessui|base-ui|react-aria|mui)-/.test(id);
              const cssOf = (e, lasting) => {
                const tag = e.tagName.toLowerCase();
                if (e.id && !(lasting && madeUp(e.id)) && alone('#' + CSS.escape(e.id))) return '#' + CSS.escape(e.id);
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
                  case 'H1': case 'H2': case 'H3': return 'heading';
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
                if (!item) return [null, ''];
                return [item, tidy((item.innerText || '').split('\\n').map((line) => line.trim()).find((line) => line && line !== name))];
              };
              const quoted = (text) => '"' + text.replace(/\\\\/g, '\\\\\\\\').replace(/"/g, '\\\\"') + '"';
              // the element by its place under the closest block that has an id: found whatever its name, the last resort
              const placeOf = (e) => {
                const path = [];
                for (let at = e; at && at !== document.body; at = at.parentElement) {
                  if (at.id && !madeUp(at.id) && alone('#' + CSS.escape(at.id))) { path.unshift('#' + CSS.escape(at.id)); return path.join(' > '); }
                  const alike = at.parentElement ? [...at.parentElement.children].filter((other) => other.tagName === at.tagName) : [at];
                  path.unshift(at.tagName.toLowerCase() + (alike.length > 1 ? ':nth-of-type(' + (alike.indexOf(at) + 1) + ')' : ''));
                }
                return ['body', ...path].join(' > ');
              };
              // the ways to find an element, the closest to what a person sees first, an id made up after any other: [kind, text, role]
              const waysTo = (e, i) => {
                const ways = [], name = named[i], tag = e.tagName.toLowerCase(), css = cssOf(e, true);
                const field = ['INPUT', 'SELECT', 'TEXTAREA'].includes(e.tagName);
                const written = field ? '' : tidy(e.textContent);
                for (const one of new Set([name, written])) if (one) ways.push(['role', one, roleOf(e)]);
                if (field && name) ways.push(['label', name, '']);
                if (css) ways.push(['css', css, '']);
                if (field && e.getAttribute('placeholder')) ways.push(['placeholder', e.getAttribute('placeholder'), '']);
                if (!field) for (const one of new Set([written, name])) if (one) ways.push(['text', one, '']);
                const label = e.getAttribute('aria-label'), href = e.getAttribute('href');
                const own = label ? tag + '[aria-label=' + quoted(label) + ']' : href ? tag + '[href=' + quoted(href) + ']'
                  : written ? tag + ':has-text(' + quoted(written) + ')' : tag;
                if (href) ways.push(['css', tag + '[href=' + quoted(href) + ']', '']);
                const [block, item] = itemOf(e, name);
                if (item) {
                  const blockTag = block.tagName.toLowerCase();
                  for (const kind of ['', ...[...block.classList].slice(0, 3).map((one) => '.' + CSS.escape(one))]) {
                    ways.push(['css', blockTag + kind + ':has-text(' + quoted(item) + ') ' + own, '']);
                  }
                }
                ways.push(['css', placeOf(e), '']);
                if (e.id) ways.push(['css', '#' + CSS.escape(e.id), '']);
                return ways;
              };
              const lines = elements.map((e, i) => {
                const name = named[i];
                const css = cssOf(e);
                let line = '- ' + roleOf(e) + ' "' + name + '"';
                if (css) line += ' css=' + css;
                if (named.filter((other) => other === name).length > 1) {
                  const [, item] = itemOf(e, name);
                  if (item) line += ' (of "' + item + '")';
                }
                return line;
              });
              return { text: lines.join('\\n'), elements, waysTo };
            }""";

    /** Whether what a way finds is the element listed there — or, for a link or a button found by its text, that text in it. */
    private static final String SAME = """
            (listed, [at, found, inside]) => {
              const element = listed.elements[at];
              return element === found || inside && ['A', 'BUTTON'].includes(element.tagName) && element.contains(found);
            }""";

    /** The places of the elements listed that the map calls that: named as the map's reading names them. */
    private static final String CALLED = "(listed, {role, name, links, openers, headings}) => {\n" + PageOutliner.HELPERS + """
              // the map's file has no quotes nor semicolons, and cuts a long name short
              const written = (text) => text.replace(/"/g, "'").replace(/;/g, ',');
              const cut = name.endsWith('…') ? name.slice(0, -1) : null;
              const same = (text) => written(text) === name || cut !== null && written(text).startsWith(cut);
              const is = (e) => role === '' ? e.matches(openers) : role === 'link' ? e.matches(links) : role === 'heading' ? e.matches(headings) : roleOf(e) === role;
              return listed.elements.map((e, at) => ({ e, at }))
                .filter(({ e }) => is(e) && same(role === 'heading' ? tidy(e.innerText) : nameOf(e)) && !e.disabled && e.getAttribute('aria-disabled') !== 'true')
                .map(({ at }) => at);
            }""";

    private static final String ONE_ADDRESS = "(listed, at) => at.every((one) => listed.elements[one].href && listed.elements[one].href === listed.elements[at[0]].href)";
    /** All an element's words, when some of them are out of view; empty when it shows them all. */
    private static final String HIDDEN_WORDS = """
            (listed, at) => {
              const tidy = (text) => (text || '').replace(/\\s+/g, ' ').trim().slice(0, 80);
              const element = listed.elements[at], all = tidy(element.textContent);
              return all.toLowerCase() === tidy(element.innerText).toLowerCase() ? '' : all;
            }""";

    private ElementLister() {}

    /** The targets that find, each alone, the elements in view that the map calls that ({@code Browser.called}). */
    static List<Target> called(Page page, String role, String name, Function<Target, Locator> locator) {
        JSHandle listed = page.evaluateHandle(SCRIPT, Map.of("max", MAX_MAPPED, "selector", MAPPED));
        try {
            List<Target> targets = new ArrayList<>();
            List<?> found = (List<?>) listed.evaluate(CALLED, Map.of("role", role, "name", name, "links", PageOutliner.LINKS,
                    "openers", PageOutliner.OPENERS, "headings", PageOutliner.HEADINGS));
            // several links of one name that lead to one page are one: by its name, which finds the first
            if (role.equals("link") && found.size() > 1 && Boolean.TRUE.equals(listed.evaluate(ONE_ADDRESS, found))) {
                Target byName = Target.role("link", name);
                Locator first = locator.apply(byName).first();
                if (first.count() == 1 && first.isVisible()) return List.of(byName);
            }
            for (Object at : found) {
                String hidden = String.valueOf(listed.evaluate(HIDDEN_WORDS, at));
                // the words of a menu not opened yet say what it holds today, not what it is
                Target target = target(listed, ((Number) at).intValue() + 1, locator, way -> hidden.isEmpty() || !way.text().contains(hidden));
                if (target != null) targets.add(target);
            }
            return targets;
        } finally {
            listed.dispose();
        }
    }

    /** The page's elements a step can act on, as the page keeps them until it is left: read their lines, find one again. */
    static JSHandle list(Page page) {
        return page.evaluateHandle(SCRIPT, Map.of("max", MAX_ELEMENTS, "selector", ACTED_ON));
    }

    /** The elements listed, one per line; empty when the page has none. */
    static String lines(JSHandle listed) {
        return String.valueOf(listed.evaluate("(listed) => listed.text"));
    }

    /**
     * The target that finds the element listed at that number, from 1, and it alone: tried on the page, never supposed.
     * Null when the list has no such number, or the element is gone from the page.
     */
    static Target target(JSHandle listed, int number, Function<Target, Locator> locator) {
        return target(listed, number, locator, way -> true);
    }

    /** The same, by a way that is {@code usable} only. */
    static Target target(JSHandle listed, int number, Function<Target, Locator> locator, Predicate<Target> usable) {
        Object ways = listed.evaluate("(listed, at) => listed.elements[at] && listed.elements[at].isConnected"
                + " ? listed.waysTo(listed.elements[at], at) : []", number - 1);
        for (Object each : (List<?>) ways) {
            List<?> way = (List<?>) each;
            Target target = target((String) way.get(0), (String) way.get(1), (String) way.get(2));
            if (target == null || !usable.test(target)) continue;
            try {
                Locator found = locator.apply(target);
                if (found.count() == 1 && (Boolean) listed.evaluate(SAME,
                        List.of(number - 1, found.elementHandle(), target.kind() == Target.Kind.TEXT))) return target;
            } catch (PlaywrightException unreadable) {
                // a way this page's names make unreadable: the next one
            }
        }
        return null;
    }

    private static Target target(String kind, String text, String role) {
        return switch (kind) {
            case "role" -> StepParser.isAriaRole(role) ? Target.role(role, text) : null;
            case "label" -> Target.of(Target.Kind.LABEL, text);
            case "placeholder" -> Target.of(Target.Kind.PLACEHOLDER, text);
            case "text" -> Target.of(Target.Kind.TEXT, text);
            default -> Target.of(Target.Kind.CSS, text);
        };
    }
}
