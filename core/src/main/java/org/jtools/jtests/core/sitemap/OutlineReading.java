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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser.OutlineField;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * What a site map keeps of a page a browser outlined — the analysis', or one a test reached in Build —: its texts
 * scrubbed of the login, on one line, without the file's own marks; its forms with their fields, which its buttons and
 * fields then leave out; the others of one name told once, with how many.
 */
public final class OutlineReading {

    static final int MAX_CONTROLS = 15;
    static final int MAX_HEADINGS = 6;
    static final int MAX_FORMS = 3;
    static final int MAX_FIELDS = 10;
    static final int MAX_TEXT = 60;

    private final Credentials login;

    public OutlineReading(Credentials login) {
        this.login = login;
    }

    /** The page of that key: its outline, the buttons and fields a menu or tab it opened showed, and its links. */
    SiteMap.Page page(String key, PageOutline outline, List<String> revealed, List<SiteMap.Link> links, boolean foundByATest) {
        List<SiteMap.Form> forms = outline.forms().stream().limit(MAX_FORMS).map(this::form).filter(form -> !form.fields().isEmpty()).toList();
        List<String> inForms = new ArrayList<>();
        for (SiteMap.Form form : forms) {
            form.fields().forEach(field -> inForms.add(field.substring(0, field.lastIndexOf('"') + 1)));
            if (!form.sentBy().isEmpty()) inForms.add(form.sentBy());
        }
        Map<String, Integer> controls = new LinkedHashMap<>();
        List<String> all = new ArrayList<>(outline.controls());
        all.addAll(revealed);
        for (String raw : all) {
            String control = control(raw);
            if (!inForms.remove(control)) controls.merge(control, 1, Integer::sum);
        }
        List<String> shown = controls.entrySet().stream().limit(MAX_CONTROLS)
                .map(control -> control.getKey() + (control.getValue() > 1 ? " ×" + control.getValue() : "")).toList();
        List<String> headings = outline.headings().stream().map(this::text).filter(heading -> !heading.isEmpty()).distinct().limit(MAX_HEADINGS).toList();
        return new SiteMap.Page(key, text(outline.title()), headings, shown, forms, links, "", List.of(), foundByATest);
    }

    /** A form: its fields, {@code textbox "Email" (email, required)}, and the button that sends it. */
    SiteMap.Form form(OutlineForm form) {
        List<String> fields = new ArrayList<>();
        for (OutlineField field : form.fields().stream().limit(MAX_FIELDS).toList()) {
            List<String> about = new ArrayList<>();
            String type = field.type() == null ? "" : field.type().toLowerCase(Locale.ROOT);
            if (type.matches("[a-z-]{2,20}")) about.add(type);
            if (field.required()) about.add("required");
            fields.add(control(field.control()) + (about.isEmpty() ? "" : " (" + String.join(", ", about) + ")"));
        }
        return new SiteMap.Form(text(form.name()), fields, form.submit() == null || form.submit().isBlank() ? "" : control(form.submit()));
    }

    /** {@code role "name"}, as the map's file writes it. */
    public String control(String control) {
        int quote = control.indexOf('"');
        if (quote < 1) return "element \"" + text(control) + "\"";
        String role = control.substring(0, quote).strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String name = control.substring(quote + 1, control.endsWith("\"") ? control.length() - 1 : control.length());
        return (role.isEmpty() ? "element" : role) + " \"" + text(name) + "\"";
    }

    /** A text of the page as the map writes it: scrubbed of the login, on one line, without the file's own marks. */
    public String text(String text) {
        String one = login.scrub(text == null ? "" : text).replaceAll("\\s+", " ").replace('"', '\'').replace(';', ',').strip();
        return one.length() > MAX_TEXT ? one.substring(0, MAX_TEXT).strip() + "…" : one;
    }
}
