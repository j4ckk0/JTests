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

import com.microsoft.playwright.Page;

import org.jtools.jtests.core.port.Browser.OutlineField;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
import org.jtools.jtests.core.port.Browser.OutlineWay;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * What the site map reads of a page: its title, its headings — a page's name, even when it is a styled
 * {@code <span class="title">} —, its buttons and fields in view, its forms, its links, each by its place among them,
 * with its {@code href} as written and as an address, and the buttons in view, outside any form, that open a menu, a
 * tab or a list — said so by their ARIA state, or named Menu, More… Never what a field holds: a field may hold the
 * password.
 */
final class PageOutliner {

    /** The page's links, in the order their places count in. */
    static final String LINKS = "a, [role=link]";
    /** The elements among which a button that opens something is found, in the order their places count in. */
    static final String OPENERS = "button, [role=button], [role=tab], summary, [aria-haspopup], [aria-expanded]";
    /** The elements among which a button that may lead to a page is found, in the order their places count in. */
    static final String WAYS = "button, [role=button], [role=menuitem]";
    /** Where a site puts the ways to its pages. */
    private static final String NAVIGATION = "nav, [role=navigation], [role=menu], [role=menubar]";
    /** The page's forms, in the order their places count in, those in view or not. */
    static final String FORMS = "form, [role=form], [role=search]";
    /** A form's fields, in the order their places count in. */
    static final String FIELDS = "input:not([type=hidden]):not([type=submit]):not([type=button]):not([type=reset]):not([type=image]), "
            + "select, textarea, [role=textbox], [role=combobox], [role=checkbox], [role=radio], [role=switch]";
    /** What heads a page or a part of it. */
    static final String HEADINGS = "h1, h2, h3, [role=heading], [data-test=title], .title";
    /** A form's buttons. */
    static final String BUTTONS = "button, input[type=submit], input[type=button], [role=button]";
    /** The attribute {@link #mark} gives a form's fields ({@code f0}, {@code f1}…) and its button ({@code b}). */
    static final String MARKED = "data-jtests-map";

    /** The page's helpers: whether an element is in view, its name and role as a person reads them, {@code role "name"}. */
    static final String HELPERS = """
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
                const image = e.querySelector && e.querySelector('img[alt]');
                return tidy(e.getAttribute('aria-label') || label || (['INPUT', 'SELECT', 'TEXTAREA'].includes(e.tagName) || e.isContentEditable ? '' : e.innerText) || shown
                  || e.getAttribute('placeholder') || e.getAttribute('title') || e.getAttribute('alt') || (image ? image.alt : '')
                  || e.getAttribute('data-test') || e.id || '');
              };
              const roleOf = (e) => {
                if (e.getAttribute('role')) return e.getAttribute('role');
                switch (e.tagName) {
                  case 'BUTTON': return 'button';
                  case 'SELECT': return 'combobox';
                  case 'TEXTAREA': return 'textbox';
                  case 'INPUT': return ({checkbox: 'checkbox', radio: 'radio', submit: 'button', button: 'button', reset: 'button'})[e.type] || 'textbox';
                  default: return 'element';
                }
              };
              const control = (e) => roleOf(e) + ' "' + nameOf(e).replace(/"/g, "'") + '"';
            """;

    private static final String SCRIPT = "({links, openers, waysAt, navigation, formsAt, fieldsIn, buttonsIn, headed}) => {\n" + HELPERS + """
              const headings = [...document.querySelectorAll(headed)]
                .filter(visible).map((e) => tidy(e.innerText)).filter((text) => text);
              const controls = [...document.querySelectorAll('button, input:not([type=hidden]), select, textarea, '
                  + '[role=button], [role=checkbox], [role=radio], [role=tab], [role=combobox], [role=switch]')]
                .filter(visible).slice(0, 100).map(control);
              const typed = ['email', 'password', 'number', 'date', 'time', 'datetime-local', 'month', 'week', 'tel', 'url', 'search', 'file'];
              const forms = [...document.querySelectorAll(formsAt)].map((form, index) => ({ form, index })).filter(({ form }) => visible(form))
                .slice(0, 5).map(({ form, index }) => {
                const fields = [...form.querySelectorAll(fieldsIn)].filter(visible).slice(0, 12).map((e) => ({
                    control: control(e),
                    type: e.tagName === 'INPUT' && typed.includes(e.type) ? e.type : '',
                    required: !!(e.required || e.getAttribute('aria-required') === 'true')
                  }));
                const sends = [...form.querySelectorAll('button[type=submit], input[type=submit], button:not([type])')].filter(visible)[0];
                const labelledBy = form.getAttribute('aria-labelledby');
                const legend = form.querySelector('legend');
                const name = form.getAttribute('aria-label') || (labelledBy && document.getElementById(labelledBy) ? document.getElementById(labelledBy).innerText : '')
                  || (legend ? legend.innerText : '');
                const buttons = [...form.querySelectorAll(buttonsIn)].filter(visible).slice(0, 12).map(control);
                return { name: tidy(name), fields, submit: sends ? control(sends) : '', index, buttons };
              }).filter((form) => form.fields.length);
              const opens = (e) => {
                const expanded = e.getAttribute('aria-expanded');
                const popup = e.getAttribute('aria-haspopup');
                if (expanded === 'true') return false;
                if (expanded === 'false' || (popup && popup !== 'false')) return true;
                if (e.getAttribute('role') === 'tab') return e.getAttribute('aria-selected') !== 'true';
                if (e.tagName === 'SUMMARY') return !(e.parentElement && e.parentElement.open);
                return /(^|[^a-z])(menu|more|navigation|side ?(nav|bar)|drawer)([^a-z]|$)|[☰≡]/i.test(nameOf(e));
              };
              const found = [...document.querySelectorAll(links)].slice(0, 300).map((e, index) => ({
                index, name: nameOf(e), href: e.getAttribute('href') || '', address: e.href || '', visible: visible(e)
              }));
              const opening = [...document.querySelectorAll(openers)].slice(0, 300).map((e, index) => ({ e, index }))
                .filter(({ e }) => visible(e) && !e.closest('form') && !e.disabled && opens(e)
                  // a link only when it goes nowhere: a toggle, never a way to a page
                  && (e.tagName !== 'A' || /^(?!#!?\\/)(#|javascript:|$)/i.test(e.getAttribute('href') || '')))
                .slice(0, 10).map(({ e, index }) => ({ index, name: nameOf(e) }));
              // a button that only switches something on the page says so; one in a table acts on its row
              const switches = (e) => ['aria-pressed', 'aria-checked', 'aria-expanded'].some((state) => e.hasAttribute(state));
              const ways = [...document.querySelectorAll(waysAt)].slice(0, 300).map((e, index) => ({ e, index }))
                .filter(({ e }) => visible(e) && !e.disabled && e.getAttribute('aria-disabled') !== 'true' && !switches(e) && !opens(e)
                  && !e.closest('form, a, [role=link], table, [role=grid]') && !e.querySelector('a, [role=link]'))
                .map(({ e, index }) => ({ index, role: roleOf(e), name: nameOf(e), navigates: !!e.closest(navigation) }))
                .filter((way) => way.name).slice(0, 40);
              return { url: location.href, title: document.title, headings, controls, forms, links: found, openers: opening, ways };
            }""";

    /**
     * Marks the fields of the form at that place, and its button of that name — when the form is still in view with
     * the same fields —, for Playwright to find them: the elements the map read, never others that took their place.
     */
    private static final String MARK = "({formsAt, fieldsIn, buttonsIn, index, fields, button}) => {\n" + HELPERS + """
              document.querySelectorAll('[data-jtests-map]').forEach((e) => e.removeAttribute('data-jtests-map'));
              const form = document.querySelectorAll(formsAt)[index];
              if (!form || !visible(form)) return false;
              const found = [...form.querySelectorAll(fieldsIn)].filter(visible).slice(0, 12);
              if (found.length !== fields.length || found.some((e, i) => control(e) !== fields[i])) return false;
              const pressed = [...form.querySelectorAll(buttonsIn)].filter(visible).find((e) => control(e) === button);
              if (!pressed) return false;
              found.forEach((e, i) => e.setAttribute('data-jtests-map', 'f' + i));
              pressed.setAttribute('data-jtests-map', 'b');
              return true;
            }""";

    private PageOutliner() {}

    /** The page's outline, served with that HTTP status (0 for none). */
    static PageOutline read(Page page, int status) {
        Map<?, ?> read = (Map<?, ?>) page.evaluate(SCRIPT, Map.of("links", LINKS, "openers", OPENERS, "waysAt", WAYS, "navigation", NAVIGATION, "formsAt", FORMS, "fieldsIn", FIELDS,
                "buttonsIn", BUTTONS, "headed", HEADINGS));
        List<OutlineLink> links = new ArrayList<>();
        for (Object item : (List<?>) read.get("links")) {
            Map<?, ?> link = (Map<?, ?>) item;
            links.add(new OutlineLink(((Number) link.get("index")).intValue(), text(link.get("name")), text(link.get("href")),
                    text(link.get("address")), Boolean.TRUE.equals(link.get("visible"))));
        }
        List<OutlineForm> forms = new ArrayList<>();
        for (Object item : (List<?>) read.get("forms")) {
            Map<?, ?> form = (Map<?, ?>) item;
            List<OutlineField> fields = new ArrayList<>();
            for (Object one : (List<?>) form.get("fields")) {
                Map<?, ?> field = (Map<?, ?>) one;
                fields.add(new OutlineField(text(field.get("control")), text(field.get("type")), Boolean.TRUE.equals(field.get("required"))));
            }
            forms.add(new OutlineForm(text(form.get("name")), fields, text(form.get("submit")), ((Number) form.get("index")).intValue(),
                    texts(form.get("buttons"))));
        }
        List<OutlineOpener> openers = new ArrayList<>();
        for (Object item : (List<?>) read.get("openers")) {
            Map<?, ?> opener = (Map<?, ?>) item;
            openers.add(new OutlineOpener(((Number) opener.get("index")).intValue(), text(opener.get("name"))));
        }
        List<OutlineWay> ways = new ArrayList<>();
        for (Object item : (List<?>) read.get("ways")) {
            Map<?, ?> way = (Map<?, ?>) item;
            ways.add(new OutlineWay(((Number) way.get("index")).intValue(), text(way.get("role")), text(way.get("name")),
                    Boolean.TRUE.equals(way.get("navigates"))));
        }
        return new PageOutline(text(read.get("url")), status, text(read.get("title")), texts(read.get("headings")), texts(read.get("controls")), forms,
                links, openers, ways);
    }

    /**
     * Marks that form's fields and that button of it, {@link #MARKED}: whether they are still there, the form at its
     * place with the same fields in view.
     */
    static boolean mark(Page page, OutlineForm form, String button) {
        List<String> fields = form.fields().stream().map(OutlineField::control).toList();
        return Boolean.TRUE.equals(page.evaluate(MARK, Map.of("formsAt", FORMS, "fieldsIn", FIELDS, "buttonsIn", BUTTONS, "index", form.index(),
                "fields", fields, "button", button)));
    }

    /** The marks taken away: the page as the site drew it. */
    static void unmark(Page page) {
        page.evaluate("() => document.querySelectorAll('[" + MARKED + "]').forEach((e) => e.removeAttribute('" + MARKED + "'))");
    }

    private static String text(Object value) { return value == null ? "" : value.toString(); }

    private static List<String> texts(Object values) {
        List<String> texts = new ArrayList<>();
        if (values instanceof List<?> list) for (Object value : list) texts.add(text(value));
        return texts;
    }
}
