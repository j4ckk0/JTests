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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A site map as its {@code site.md} holds it: a page per section, then the user's notes. Written for a person to
 * read — and to write in, under "Notes" —, read back as the model's data: a file is not trusted more than a model,
 * so a line that is not as JTests writes it is left out, and every address must be a page key. A button a test used
 * to go from page to page is written among the links, with its role: {@code button "Checkout" → /checkout}.
 */
public final class SiteMapMarkdown {

    static final String NOTES = "## Notes";
    static final String NOTES_HINT = "<!-- What you write below is kept when the site is analysed again, and given to the model with "
            + "the map: what a page is called, where something is, what never to press. -->";

    /** What a form's line says before the writes its buttons sent, which the analysis stopped. */
    private static final String WRITES_STOPPED = "the analysis stopped what it sends: ";
    private static final Pattern TITLE = Pattern.compile("# Site map — (https?://\\S+)");
    private static final Pattern ANALYSED = Pattern.compile("Analysed by JTests on ([0-9: -]+)\\.");
    private static final String IN_PART = "In part only: ";
    /** What a map that reached every page says of itself: a file that does not say it is read as a partial map. */
    private static final String COMPLETE = "Every page its links lead to is here.";
    static final String NOT_SAID = "Its file does not say the analysis reached every page: analyse the site again.";
    private static final String ABOUT = "About the site: ";
    private static final String DESCRIBED_BY = "Purposes and other names written by: ";
    private static final Pattern CONTROL = Pattern.compile("[a-z]+ \"[^\"]*\"(?: ×\\d+)?");
    private static final Pattern LINK = Pattern.compile("(?:([a-z]+) )?\"([^\"]*)\" → (\\S+)(?: \\(in the menu \"([^\"]*)\"\\))?");
    /**
     * A form's line: its name, when it has one, its fields, the button that sends it, the button of another form that
     * showed it, and the writes its buttons sent that the analysis stopped; a file of 1.4 has the first three only.
     */
    private static final Pattern FORM = Pattern.compile("- Form(?: \"([^\"]*)\")?: (.*?)(?: — sent by ([a-z]+ \"[^\"]*\"))?"
            + "(?: — shown by ([a-z]+ \"[^\"]*\"))?(?: — " + WRITES_STOPPED + "(.*))?");
    private static final Pattern FIELD = Pattern.compile("[a-z]+ \"[^\"]*\"(?: \\([a-z, -]+\\))?");
    private static final String FOUND_BY_A_TEST = "- Found by a test, not by a link.";
    private static final String SEPARATOR = "; ";

    private SiteMapMarkdown() {}

    public static String write(SiteMap map) {
        StringBuilder md = new StringBuilder();
        md.append("# Site map — ").append(map.origin()).append("\n\n");
        if (map.analysedAt().isEmpty()) {
            md.append("Not analysed yet: \"Analyse the site\" maps its pages; what you write under \"Notes\" is kept.\n\n");
        } else {
            md.append("Analysed by JTests on ").append(map.analysedAt()).append(".\n");
            if (map.stoppedShort().isEmpty()) md.append(COMPLETE).append('\n');
            else md.append(IN_PART).append(map.stoppedShort().replaceAll("\\s+", " ")).append('\n');
            if (!map.summary().isEmpty()) md.append(ABOUT).append(oneLine(map.summary())).append('\n');
            if (!map.describedBy().isEmpty()) md.append(DESCRIBED_BY).append(oneLine(map.describedBy())).append('\n');
            md.append("\"Analyse the site\" renews the pages; what you write under \"Notes\" is kept.\n\n");
        }
        md.append("## Pages\n\n");
        for (SiteMap.Page page : map.pages()) {
            md.append("### ").append(page.key()).append('\n');
            if (!page.purpose().isEmpty()) md.append("- Purpose: ").append(oneLine(page.purpose())).append('\n');
            if (!page.names().isEmpty()) md.append("- Also called: ").append(String.join(SEPARATOR, page.names())).append('\n');
            if (page.foundByATest()) md.append(FOUND_BY_A_TEST).append('\n');
            if (!page.title().isEmpty()) md.append("- Title: ").append(page.title()).append('\n');
            if (!page.headings().isEmpty()) md.append("- Headings: ").append(String.join(SEPARATOR, page.headings())).append('\n');
            if (!page.controls().isEmpty()) md.append("- Buttons and fields: ").append(String.join(SEPARATOR, page.controls())).append('\n');
            for (SiteMap.Form form : page.forms()) {
                md.append("- Form").append(form.name().isEmpty() ? "" : " \"" + form.name() + "\"").append(": ").append(String.join(", ", form.fields()))
                        .append(form.sentBy().isEmpty() ? "" : " — sent by " + form.sentBy())
                        .append(form.openedBy().isEmpty() ? "" : " — shown by " + form.openedBy())
                        .append(form.writesStopped().isEmpty() ? "" : " — " + WRITES_STOPPED + String.join(SEPARATOR, form.writesStopped())).append('\n');
            }
            if (!page.links().isEmpty()) {
                md.append("- Links: ").append(String.join(SEPARATOR, page.links().stream().map(link -> link.describe() + " → " + link.to()
                        + (link.menu().isEmpty() ? "" : " (in the menu \"" + link.menu() + "\")")).toList()))
                        .append('\n');
            }
            md.append('\n');
        }
        md.append(NOTES).append("\n\n").append(NOTES_HINT).append('\n');
        if (!map.notes().isEmpty()) md.append('\n').append(map.notes()).append('\n');
        return md.toString();
    }

    /** The map the text holds; {@link SiteMap#NONE} when it is none. */
    public static SiteMap read(String markdown) {
        if (markdown == null || markdown.isBlank()) return SiteMap.NONE;
        String origin = "", analysedAt = "", stoppedShort = "", summary = "", describedBy = "";
        boolean saysComplete = false;
        List<SiteMap.Page> pages = new ArrayList<>();
        PageLines page = null;
        String[] lines = markdown.split("\\R", -1);
        int i = 0;
        for (; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.equals(NOTES)) break;
            Matcher title = TITLE.matcher(line);
            Matcher analysed = ANALYSED.matcher(line);
            if (title.matches()) {
                origin = originOf(title.group(1));
            } else if (analysed.matches()) {
                analysedAt = analysed.group(1).strip();
            } else if (line.startsWith(ABOUT) && page == null && pages.isEmpty()) {
                summary = line.substring(ABOUT.length()).strip();
            } else if (line.startsWith(DESCRIBED_BY) && page == null && pages.isEmpty()) {
                describedBy = line.substring(DESCRIBED_BY.length()).strip();
            } else if (line.equals(COMPLETE) && page == null && pages.isEmpty()) {
                saysComplete = true;
            } else if (line.startsWith(IN_PART) && page == null && pages.isEmpty()) {
                stoppedShort = line.substring(IN_PART.length()).strip();
            } else if (line.startsWith("### ")) {
                if (page != null) pages.add(page.page());
                String key = line.substring(4).strip();
                page = PageKey.WRITTEN.matcher(key).matches() ? new PageLines(key) : null;
            } else if (page != null) {
                page.read(line);
            }
        }
        if (page != null) pages.add(page.page());
        String notes = i < lines.length ? String.join("\n", List.of(lines).subList(i + 1, lines.length)) : "";
        notes = notes.replaceAll("(?s)<!--.*?-->", "").strip();
        if (origin.isEmpty()) return SiteMap.NONE;
        if (!analysedAt.isEmpty() && stoppedShort.isEmpty() && !saysComplete) stoppedShort = NOT_SAID;
        return new SiteMap(origin, analysedAt, stoppedShort, pages, notes, summary, describedBy);
    }

    private static String oneLine(String text) { return text.replaceAll("\\s+", " ").strip(); }

    private static String originOf(String address) {
        try {
            URI url = URI.create(address);
            return url.getHost() == null ? "" : url.getScheme() + "://" + url.getRawAuthority();
        } catch (IllegalArgumentException notAnAddress) {
            return "";
        }
    }

    /** A page's lines as they are read. */
    private static final class PageLines {
        private final String key;
        private String title = "", purpose = "";
        private final List<String> names = new ArrayList<>();
        private final List<String> headings = new ArrayList<>(), controls = new ArrayList<>();
        private final List<SiteMap.Form> forms = new ArrayList<>();
        private final List<SiteMap.Link> links = new ArrayList<>();
        private boolean foundByATest;

        PageLines(String key) { this.key = key; }

        void read(String line) {
            if (line.startsWith("- Purpose: ")) {
                purpose = line.substring(11).strip();
            } else if (line.startsWith("- Also called: ")) {
                for (String name : line.substring(15).split(SEPARATOR)) if (!name.isBlank()) names.add(name.strip());
            } else if (line.startsWith("- Title: ")) {
                title = line.substring(9).strip();
            } else if (line.startsWith("- Headings: ")) {
                for (String heading : line.substring(12).split(SEPARATOR)) if (!heading.isBlank()) headings.add(heading.strip());
            } else if (line.startsWith("- Buttons and fields: ")) {
                for (String control : line.substring(22).split(SEPARATOR)) if (CONTROL.matcher(control.strip()).matches()) controls.add(control.strip());
            } else if (line.equals(FOUND_BY_A_TEST)) {
                foundByATest = true;
            } else if (line.startsWith("- Form")) {
                Matcher form = FORM.matcher(line);
                if (!form.matches()) return;
                List<String> fields = new ArrayList<>();
                Matcher field = FIELD.matcher(form.group(2));
                while (field.find()) fields.add(field.group());
                List<String> stopped = new ArrayList<>();
                if (form.group(5) != null) for (String write : form.group(5).split(SEPARATOR)) if (!write.isBlank()) stopped.add(write.strip());
                if (!fields.isEmpty()) forms.add(new SiteMap.Form(form.group(1), fields, form.group(3), form.group(4), stopped));
            } else if (line.startsWith("- Links: ")) {
                for (String written : line.substring(9).split(SEPARATOR)) {
                    Matcher link = LINK.matcher(written.strip());
                    if (link.matches() && PageKey.WRITTEN.matcher(link.group(3)).matches()) {
                        links.add(new SiteMap.Link(link.group(2), link.group(3), link.group(1), link.group(4)));
                    }
                }
            }
        }

        SiteMap.Page page() { return new SiteMap.Page(key, title, headings, controls, forms, links, purpose, names, foundByATest); }
    }
}
