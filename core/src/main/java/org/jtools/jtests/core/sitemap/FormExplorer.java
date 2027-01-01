package org.jtools.jtests.core.sitemap;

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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * What a page's forms show once filled, for a site's map: each button that does not send its form pressed, the sub-forms
 * and pages it shows kept. A write it tries is stopped by the browser, and told on its form.
 */
final class FormExplorer {

    /** How many buttons of a page's forms, and of the sub-forms they show, are pressed at most. */
    static final int MAX_PRESSES = 8;

    /** A button of a form pressed, its fields filled first: one step of the way to a sub-form, played again to come back to it. */
    private record Press(OutlineForm form, String button) {}

    /** What pressing a page's forms' buttons found: its forms with the sub-forms they showed, the pages they led to. */
    private static final class Pressing {
        final String key, address;
        final List<SiteMap.Form> forms;
        final List<SiteMap.Link> links;
        int presses;

        Pressing(SiteMap.Page page, String address) {
            this.key = page.key();
            this.address = address;
            this.forms = new ArrayList<>(page.forms());
            this.links = new ArrayList<>(page.links());
        }

        void shown(SiteMap.Form form) {
            if (forms.stream().noneMatch(form::same)) forms.add(form);
        }

        void stopped(SiteMap.Form form, String write) {
            for (int i = 0; i < forms.size(); i++) {
                if (forms.get(i).same(form)) {
                    forms.set(i, forms.get(i).withWriteStopped(write));
                    return;
                }
            }
            forms.add(form.withWriteStopped(write));
        }
    }

    private final SiteSurvey survey;
    /** The forms' buttons pressed so far, on any page, by the form's name and fields: a search in every page's header is pressed once. */
    private final Set<String> pressed = new HashSet<>();

    FormExplorer(SiteSurvey survey) { this.survey = survey; }

    /** Whether a page that deep has forms to press: only a browser that sends nothing but reads presses any. */
    boolean hasToTry(PageOutline outline, int depth) {
        return survey.onlyReads && depth < SiteSurvey.MAX_DEPTH && outline.forms().stream().anyMatch(FormValues::fillable);
    }

    /** The page with what its forms' buttons showed: sub-forms, and links to the pages they led to. */
    SiteMap.Page explore(SiteMap.Page page, PageOutline outline, int depth) throws BrowserException {
        Pressing found = new Pressing(page, outline.url());
        explore(found, outline, outline.forms(), depth, List.of());
        return page.withForms(found.forms).withLinks(found.links);
    }

    /**
     * Each button of the forms in view pressed in turn, their fields filled: a sub-form it shows is pressed in turn,
     * one level deeper; a page it leads to is mapped as it shows then; a write it sends, stopped, is told on its form.
     * After each, the page is opened again and the presses that led there played again.
     */
    private void explore(Pressing found, PageOutline state, List<OutlineForm> toPress, int depth, List<Press> chain) throws BrowserException {
        if (depth >= SiteSurvey.MAX_DEPTH) return;
        for (OutlineForm form : toPress) {
            if (!FormValues.fillable(form)) continue;
            SiteMap.Form read = survey.reading.form(form);
            for (String button : form.buttons()) {
                if (!RiskyNames.pressable(survey.reading.text(nameOf(button)))) continue;
                if (!pressed.add(read.name() + read.fields() + button)) continue;
                if (found.presses >= MAX_PRESSES || survey.isOver()) return;
                found.presses++;
                // what the page sent on its own until now is not this button's
                survey.browser.takeRefusedWrites();
                PageOutline after;
                try {
                    after = survey.browser.press(form, FormValues.of(form, survey.today()), button);
                } catch (BrowserException notPressed) {
                    after = null;
                }
                List<String> writes = survey.browser.takeRefusedWrites();
                if (!writes.isEmpty()) {
                    for (String write : writes) found.stopped(read, survey.reading.control(button) + " → " + survey.reading.text(write));
                } else if (after != null) {
                    String to = survey.key(after.url());
                    if (to != null && !to.equals(found.key)) {
                        ledTo(found, after, to, button, depth + 1);
                    } else if (to != null) {
                        List<OutlineForm> shown = after.forms().stream().filter(one -> state.forms().stream().noneMatch(before -> sameForm(before, one)))
                                .toList();
                        for (OutlineForm sub : shown) found.shown(survey.reading.form(sub).openedBy(survey.reading.control(button)));
                        List<Press> deeper = new ArrayList<>(chain);
                        deeper.add(new Press(form, button));
                        if (!shown.isEmpty()) explore(found, after, shown, depth + 1, deeper);
                    }
                }
                if (!backTo(found.address, chain)) return;
            }
        }
    }

    /** A page a form's button led to, mapped as it showed then, linked by that button; the pages its own links lead to queued. */
    private void ledTo(Pressing found, PageOutline after, String to, String button, int depth) {
        SiteMap.Link link = new SiteMap.Link(survey.reading.text(nameOf(button)), to, "button");
        if (!found.links.contains(link)) found.links.add(link);
        if (survey.pages.containsKey(to) || survey.seen.contains(to)) return;
        if (survey.pages.size() >= SiteSurvey.MAX_PAGES) {
            survey.notRead.add(to);
            return;
        }
        survey.seen.add(to);
        List<SiteMap.Link> links = new ArrayList<>();
        for (OutlineLink one : after.links()) {
            String name = survey.reading.text(one.name());
            if (!one.visible() || !SiteSurvey.followsAnAddress(one.href()) || RiskyNames.risky(name, one.href())) continue;
            String next = survey.key(one.address());
            if (next == null || next.equals(to)) continue;
            survey.enqueue(one.address(), next, depth + 1);
            SiteMap.Link kept = new SiteMap.Link(name, next);
            if (!name.isEmpty() && !links.contains(kept) && links.size() < LinkExplorer.MAX_LINKS) links.add(kept);
        }
        survey.pages.put(to, survey.reading.page(to, after, List.of(), links, false));
    }

    private boolean backTo(String address, List<Press> chain) {
        return survey.backTo(address, () -> {
            for (Press press : chain) survey.browser.press(press.form(), FormValues.of(press.form(), survey.today()), press.button());
        });
    }

    /** {@code Next} of {@code button "Next"}. */
    private static String nameOf(String control) {
        int quote = control.indexOf('"');
        return quote < 0 ? control : control.substring(quote + 1, control.endsWith("\"") && control.length() > quote + 1 ? control.length() - 1 : control.length());
    }

    private static boolean sameForm(OutlineForm one, OutlineForm other) {
        return one.name().equals(other.name()) && one.fields().equals(other.fields());
    }
}
