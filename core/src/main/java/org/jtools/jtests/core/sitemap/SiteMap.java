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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;

/**
 * What JTests knows of a site's pages, as its analysis found them — or nothing before one —, with those a test reached
 * in Build behind a button or a form: each page by its {@link PageKey}, what it shows, where its links lead; why the
 * analysis stopped before it had reached every page, when it did (empty otherwise); the notes the user wrote for the
 * model; and what a model said of the site in one sentence, {@code describedBy} naming that model (empty when none
 * did). Kept in the site's {@code site.md} ({@link SiteMapMarkdown}).
 */
public record SiteMap(String origin, String analysedAt, String stoppedShort, List<Page> pages, String notes, String summary, String describedBy) {

    public static final SiteMap NONE = new SiteMap("", "", "", List.of(), "");
    /** On how many pages at least, and on what share of them, a button or a link is the site's own rather than a page's. */
    static final int SHARED_PAGES = 3;
    static final double SHARED_SHARE = 0.6;
    /** How many pages of a family that the analysis did not read are told. */
    static final int UNREAD_PER_FAMILY = 5;

    /**
     * A page: its key, title, headings, the buttons and fields in view — {@code button "Add to cart" ×6} when six
     * share a name —, its forms, and its links; then, as a model put it, what a person does there and the other names
     * people give it ("products", "catalogue"), which the words of a step are matched against; and whether a test
     * found it, in Build, rather than the analysis by a link.
     */
    public record Page(String key, String title, List<String> headings, List<String> controls, List<Form> forms, List<Link> links,
                       String purpose, List<String> names, boolean foundByATest) {
        public Page {
            headings = List.copyOf(headings);
            controls = List.copyOf(controls);
            forms = List.copyOf(forms);
            links = List.copyOf(links);
            purpose = purpose == null ? "" : purpose.strip();
            names = List.copyOf(names);
        }

        /** A page as the analysis found it, before a model said what it is for. */
        public Page(String key, String title, List<String> headings, List<String> controls, List<Link> links) {
            this(key, title, headings, controls, List.of(), links, "", List.of(), false);
        }

        public Page(String key, String title, List<String> headings, List<String> controls, List<Link> links, String purpose, List<String> names) {
            this(key, title, headings, controls, List.of(), links, purpose, names, false);
        }

        public Page described(String what, List<String> called) {
            return new Page(key, title, headings, controls, forms, links, what, called, foundByATest);
        }

        public Page withLinks(List<Link> kept) {
            return new Page(key, title, headings, controls, forms, kept, purpose, names, foundByATest);
        }

        public Page withForms(List<Form> found) {
            return new Page(key, title, headings, controls, found, links, purpose, names, foundByATest);
        }
    }

    /**
     * A link of a page: its name, and the key of the page it leads to; {@code by} is empty for a link, and for a
     * button or field that leads there — one a test used, or a form's button the analysis pressed —, its role or how
     * the test found it: {@code button}, {@code label}. {@code menu}: the button that shows the link, for one the page
     * hides until its menu is opened; empty for a link in view. The same link in a menu and in view is one link.
     */
    public record Link(String name, String to, String by, String menu) {
        public Link {
            by = by == null ? "" : by;
            menu = menu == null ? "" : menu;
        }

        public Link(String name, String to, String by) { this(name, to, by, ""); }

        public Link(String name, String to) { this(name, to, ""); }

        /** This link, shown once that button is pressed. */
        public Link inTheMenu(String button) { return new Link(name, to, by, button); }

        @Override
        public boolean equals(Object other) {
            return other instanceof Link link && name.equals(link.name) && to.equals(link.to) && by.equals(link.by);
        }

        @Override
        public int hashCode() { return Objects.hash(name, to, by); }

        /** Whether a button or a field leads there, not a link: a way the analysis' links alone would lose. */
        public boolean byAControl() { return !by.isEmpty(); }

        /** {@code "Cart"} for a link, {@code button "Checkout"} for what a test used: as the map's file and the model read it. */
        public String describe() { return (by.isEmpty() ? "" : by + " ") + "\"" + name + "\""; }
    }

    /**
     * A form of a page: its name (empty when it has none), its fields — {@code textbox "Email" (email, required)} —, the
     * button that sends it (empty when none is in view); the button of another form that showed it — a sub-form — (empty
     * when the page shows it at once); and what its buttons sent that the analysis stopped, {@code button "Preview" →
     * POST /reports/preview}.
     */
    public record Form(String name, List<String> fields, String sentBy, String openedBy, List<String> writesStopped) {
        public Form {
            name = name == null ? "" : name;
            fields = List.copyOf(fields);
            sentBy = sentBy == null ? "" : sentBy;
            openedBy = openedBy == null ? "" : openedBy;
            writesStopped = List.copyOf(writesStopped);
        }

        /** A form the page shows at once, nothing pressed in it. */
        public Form(String name, List<String> fields, String sentBy) {
            this(name, fields, sentBy, "", List.of());
        }

        /** This form, shown by that button of another. */
        public Form openedBy(String button) {
            return new Form(name, fields, sentBy, button, writesStopped);
        }

        /** This form, with a write one of its buttons sent, which the analysis stopped. */
        public Form withWriteStopped(String write) {
            if (writesStopped.contains(write)) return this;
            List<String> all = new ArrayList<>(writesStopped);
            all.add(write);
            return new Form(name, fields, sentBy, openedBy, all);
        }

        /** Whether it is that form: the same name and fields, wherever it was shown. */
        public boolean same(Form other) {
            return name.equals(other.name) && fields.equals(other.fields);
        }

        /** {@code form "Login": textbox "Username", textbox "Password" (password) → button "Log in"}, its first fields only. */
        public String describe(int most) {
            List<String> told = fields.subList(0, Math.min(most, fields.size()));
            return "form" + (name.isEmpty() ? "" : " \"" + name + "\"") + ": " + String.join(", ", told) + (fields.size() > told.size() ? "…" : "")
                    + (sentBy.isEmpty() ? "" : " → " + sentBy) + (openedBy.isEmpty() ? "" : ", shown by " + openedBy);
        }
    }

    /** The buttons, fields and links most pages show — the site's own, its menu and its cart —, said once rather than with each page. */
    public record Shared(List<String> controls, List<Link> links) {
        public boolean isEmpty() { return controls.isEmpty() && links.isEmpty(); }
    }

    /** A map no model described. */
    public SiteMap(String origin, String analysedAt, String stoppedShort, List<Page> pages, String notes) {
        this(origin, analysedAt, stoppedShort, pages, notes, "", "");
    }

    public SiteMap {
        stoppedShort = stoppedShort == null ? "" : stoppedShort.strip();
        pages = List.copyOf(pages);
        notes = notes == null ? "" : notes.strip();
        summary = summary == null ? "" : summary.strip();
        describedBy = describedBy == null ? "" : describedBy.strip();
    }

    /**
     * Whether the analysis reached every page the site's links lead to: only then is an address it does not know
     * no page of the site — a map stopped short, or made without the login, knows only some.
     */
    public boolean complete() { return !analysedAt.isEmpty() && stoppedShort.isEmpty() && !pages.isEmpty(); }

    public boolean isEmpty() { return pages.isEmpty(); }

    public Optional<Page> page(String key) {
        return pages.stream().filter(page -> page.key().equals(key)).findFirst();
    }

    /**
     * Whether the map knows that page, or one of its family — {@code /orders/7} for {@code /orders/12}: the analysis
     * visits a few of the pages that differ by a number only.
     */
    public boolean knows(String key) { return keyKnown(key) != null; }

    /** The key of the page the map has for that one: itself, else one of its family; null when it has none. */
    public String keyKnown(String key) {
        if (key == null) return null;
        if (page(key).isPresent()) return key;
        String family = PageKey.family(key);
        return family == null ? null
                : pages.stream().map(Page::key).filter(known -> family.equals(PageKey.family(known))).findFirst().orElse(null);
    }

    /**
     * The pages links lead to that the analysis did not read, by their key, each with the names its links give it; a
     * few of each family — a fourth order, a fifth —, never a calendar's every day.
     */
    public Map<String, List<String>> unread() {
        Map<String, List<String>> unread = new LinkedHashMap<>();
        Map<String, Integer> families = new HashMap<>();
        for (Page page : pages) {
            for (Link link : page.links()) {
                if (link.name().isEmpty() || page(link.to()).isPresent()) continue;
                String family = PageKey.family(link.to());
                if (family != null && !unread.containsKey(link.to()) && families.merge(family, 1, Integer::sum) > UNREAD_PER_FAMILY) continue;
                List<String> names = unread.computeIfAbsent(link.to(), key -> new ArrayList<>());
                if (!names.contains(link.name())) names.add(link.name());
            }
        }
        return unread;
    }

    public List<String> keys() { return pages.stream().map(Page::key).toList(); }

    public SiteMap withNotes(String written) { return new SiteMap(origin, analysedAt, stoppedShort, pages, written, summary, describedBy); }

    /** The map with what a model said of the site and of each page. */
    public SiteMap described(String about, List<Page> describedPages, String model) {
        return new SiteMap(origin, analysedAt, stoppedShort, describedPages, notes, about, model);
    }

    /** The map with that page, in place of the page of its key when it has one. */
    public SiteMap withPage(Page page) {
        Map<String, Page> all = byKey();
        all.put(page.key(), page);
        return new SiteMap(origin, analysedAt, stoppedShort, List.copyOf(all.values()), notes, summary, describedBy);
    }

    /** The map with that link added to the page {@code from}, which it must know, and the page it leads to. */
    public SiteMap withLink(String from, Link link) {
        Optional<Page> page = page(from);
        if (page.isEmpty() || !knows(link.to()) || page.get().links().contains(link)) return this;
        List<Link> links = new ArrayList<>(page.get().links());
        links.add(link);
        return withPage(page.get().withLinks(links));
    }

    /**
     * This map — an analysis just made — with the notes of {@code before}, the map its file held, and what tests
     * found on it: the pages they reached that this one lacks, and the buttons and fields that led from page to page.
     * An analysis follows links only: it would lose them.
     */
    public SiteMap keeping(SiteMap before) {
        if (before == null || !before.origin().equals(origin)) return withNotes(before == null ? notes : before.notes());
        Map<String, Page> all = byKey();
        for (Page page : before.pages()) if (page.foundByATest()) all.putIfAbsent(page.key(), page);
        for (Page page : before.pages()) {
            Page now = all.get(page.key());
            if (now == null) continue;
            List<Link> links = new ArrayList<>(now.links());
            for (Link link : page.links()) if (link.byAControl() && all.containsKey(link.to()) && !links.contains(link)) links.add(link);
            all.put(page.key(), now.withLinks(links));
        }
        return new SiteMap(origin, analysedAt, stoppedShort, List.copyOf(all.values()), before.notes(), summary, describedBy);
    }

    /**
     * The buttons, fields and links on at least {@value #SHARED_PAGES} pages, and on most of them: the site's own,
     * which a model is told once, each page then by what is its own.
     */
    public Shared shared() {
        Map<String, Integer> controls = new LinkedHashMap<>();
        Map<Link, Integer> links = new LinkedHashMap<>();
        for (Page page : pages) {
            page.controls().stream().distinct().forEach(control -> controls.merge(control, 1, Integer::sum));
            page.links().stream().filter(link -> !link.byAControl()).distinct().forEach(link -> links.merge(link, 1, Integer::sum));
        }
        return new Shared(controls.entrySet().stream().filter(count -> onMostPages(count.getValue())).map(Map.Entry::getKey).toList(),
                links.entrySet().stream().filter(count -> onMostPages(count.getValue())).map(Map.Entry::getKey).toList());
    }

    private boolean onMostPages(int count) {
        return count >= SHARED_PAGES && count >= SHARED_SHARE * pages.size();
    }

    /** The shortest way from one page to another by the pages' links, at most {@code most} of them; empty when there is none. */
    public List<Link> route(String from, String to, int most) {
        if (from == null || to == null || from.equals(to)) return List.of();
        Map<String, Page> all = byKey();
        Map<String, Link> reachedBy = new HashMap<>();
        Map<String, String> reachedFrom = new HashMap<>();
        Queue<String> queue = new ArrayDeque<>(List.of(from));
        Map<String, Integer> depth = new HashMap<>(Map.of(from, 0));
        while (!queue.isEmpty()) {
            String key = queue.poll();
            if (key.equals(to)) break;
            Page page = all.get(key);
            if (page == null || depth.get(key) >= most) continue;
            for (Link link : page.links()) {
                if (depth.containsKey(link.to())) continue;
                depth.put(link.to(), depth.get(key) + 1);
                reachedBy.put(link.to(), link);
                reachedFrom.put(link.to(), key);
                queue.add(link.to());
            }
        }
        if (!reachedBy.containsKey(to)) return List.of();
        List<Link> way = new ArrayList<>();
        for (String key = to; !key.equals(from); key = reachedFrom.get(key)) way.addFirst(reachedBy.get(key));
        return way;
    }

    private Map<String, Page> byKey() {
        Map<String, Page> all = new LinkedHashMap<>();
        for (Page page : pages) all.put(page.key(), page);
        return all;
    }
}
