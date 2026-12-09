package org.jtools.jtests.core.sitemap;


/*-
 * #%L
 * JTests core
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

import java.util.List;
import java.util.Optional;

/**
 * What JTests knows of a site's pages, as its analysis found them — or nothing before one —: each page by its
 * {@link PageKey}, what it shows, where its links lead; why the analysis stopped before it had reached every page,
 * when it did (empty otherwise); the notes the user wrote for the model; and what a model said of the site in one
 * sentence, {@code describedBy} naming that model (empty when none did). Kept in the site's {@code site.md}
 * ({@link SiteMapMarkdown}).
 */
public record SiteMap(String origin, String analysedAt, String stoppedShort, List<Page> pages, String notes, String summary, String describedBy) {

    public static final SiteMap NONE = new SiteMap("", "", "", List.of(), "");

    /**
     * A page: its key, title, headings, the buttons and fields in view — {@code button "Add to cart" ×6} when six
     * share a name —, and its links; then, as a model put it, what a person does there and the other names people
     * give it ("products", "catalogue"), which the words of a step are matched against.
     */
    public record Page(String key, String title, List<String> headings, List<String> controls, List<Link> links, String purpose,
                       List<String> names) {
        public Page {
            headings = List.copyOf(headings);
            controls = List.copyOf(controls);
            links = List.copyOf(links);
            purpose = purpose == null ? "" : purpose.strip();
            names = List.copyOf(names);
        }

        /** A page as the analysis found it, before a model said what it is for. */
        public Page(String key, String title, List<String> headings, List<String> controls, List<Link> links) {
            this(key, title, headings, controls, links, "", List.of());
        }

        public Page described(String what, List<String> called) { return new Page(key, title, headings, controls, links, what, called); }
    }

    /** A map no model described. */
    public SiteMap(String origin, String analysedAt, String stoppedShort, List<Page> pages, String notes) {
        this(origin, analysedAt, stoppedShort, pages, notes, "", "");
    }

    /** A link of a page: its name, and the key of the page it leads to. */
    public record Link(String name, String to) {}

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

    public boolean knows(String key) { return page(key).isPresent(); }

    public List<String> keys() { return pages.stream().map(Page::key).toList(); }

    public SiteMap withNotes(String written) { return new SiteMap(origin, analysedAt, stoppedShort, pages, written, summary, describedBy); }

    /** The map with what a model said of the site and of each page. */
    public SiteMap described(String about, List<Page> describedPages, String model) {
        return new SiteMap(origin, analysedAt, stoppedShort, describedPages, notes, about, model);
    }
}
