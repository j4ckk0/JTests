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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.microsoft.playwright.Page;

import org.jtools.jtests.core.port.GuidedBrowser.OutlineLink;
import org.jtools.jtests.core.port.GuidedBrowser.PageOutline;

/**
 * What the site map reads of a page: its title, its headings — a page's name, even when it is a styled
 * {@code <span class="title">} —, its buttons and fields in view, and its links, each by its place among them, with
 * its {@code href} as written and as an address. Never what a field holds: a field may hold the password.
 */
final class PageOutliner {

    /** The page's links, in the order their places count in. */
    static final String LINKS = "a, [role=link]";

    private static final String SCRIPT = """
            (links) => {
              const visible = (e) => {
                const box = e.getBoundingClientRect();
                const style = getComputedStyle(e);
                return box.width > 0 && box.height > 0 && style.visibility !== 'hidden' && style.display !== 'none';
              };
              const tidy = (text) => (text || '').replace(/\\s+/g, ' ').trim().slice(0, 80);
              const nameOf = (e) => {
                const shown = e.tagName === 'INPUT' && ['submit', 'button', 'reset'].includes(e.type) ? e.value : '';
                const label = e.labels && e.labels.length ? e.labels[0].innerText : '';
                const image = e.querySelector && e.querySelector('img[alt]');
                return tidy(e.getAttribute('aria-label') || label || (e.tagName === 'INPUT' ? '' : e.innerText) || shown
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
              const headings = [...document.querySelectorAll('h1, h2, h3, [role=heading], [data-test=title], .title')]
                .filter(visible).map((e) => tidy(e.innerText)).filter((text) => text);
              const controls = [...document.querySelectorAll('button, input:not([type=hidden]), select, textarea, '
                  + '[role=button], [role=checkbox], [role=radio], [role=tab], [role=combobox], [role=switch]')]
                .filter(visible).slice(0, 100).map((e) => roleOf(e) + ' "' + nameOf(e).replace(/"/g, "'") + '"');
              const found = [...document.querySelectorAll(links)].slice(0, 300).map((e, index) => ({
                index, name: nameOf(e), href: e.getAttribute('href') || '', address: e.href || '', visible: visible(e)
              }));
              return { url: location.href, title: document.title, headings, controls, links: found };
            }""";

    private PageOutliner() {}

    /** The page's outline, served with that HTTP status (0 for none). */
    static PageOutline read(Page page, int status) {
        Map<?, ?> read = (Map<?, ?>) page.evaluate(SCRIPT, LINKS);
        List<OutlineLink> links = new ArrayList<>();
        for (Object item : (List<?>) read.get("links")) {
            Map<?, ?> link = (Map<?, ?>) item;
            links.add(new OutlineLink(((Number) link.get("index")).intValue(), text(link.get("name")), text(link.get("href")),
                    text(link.get("address")), Boolean.TRUE.equals(link.get("visible"))));
        }
        return new PageOutline(text(read.get("url")), status, text(read.get("title")), texts(read.get("headings")), texts(read.get("controls")), links);
    }

    private static String text(Object value) { return value == null ? "" : value.toString(); }

    private static List<String> texts(Object values) {
        List<String> texts = new ArrayList<>();
        if (values instanceof List<?> list) for (Object value : list) texts.add(text(value));
        return texts;
    }
}
