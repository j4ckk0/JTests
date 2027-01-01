package org.jtools.jtests.core.document;

/*-
 * #%L
 * JTests Core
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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The text of a Word document (.docx) or a LibreOffice Writer one (.odt), as the Markdown {@code Passages} reads: its
 * title as the level-1 heading, its headings a level below — a chapter is no title —, its list items as items, its
 * tables a row a line. Both are zip archives of XML, read with the
 * JDK alone. What the reader does not see is left out — hidden text, deleted revisions, comments — and so is anything
 * the XML points to outside the file: no DTD, no external entity.
 */
final class OfficeText {

    /** The most a part of the archive may unpack to: a zip of a few kilobytes may unpack to gigabytes. */
    static final int MOST_PART_BYTES = 50_000_000;
    /** The most entries looked through for the parts read. */
    private static final int MOST_ENTRIES = 5_000;

    private static final String WORD_DOCUMENT = "word/document.xml";
    private static final String WORD_STYLES = "word/styles.xml";
    private static final String WRITER_CONTENT = "content.xml";
    private static final String WRITER_STYLES = "styles.xml";

    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String MC = "http://schemas.openxmlformats.org/markup-compatibility/2006";
    private static final String TEXT = "urn:oasis:names:tc:opendocument:xmlns:text:1.0";
    private static final String TABLE = "urn:oasis:names:tc:opendocument:xmlns:table:1.0";
    private static final String STYLE = "urn:oasis:names:tc:opendocument:xmlns:style:1.0";
    private static final String OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0";
    private static final String SVG = "urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0";

    /** A Word style's name that makes a heading: "heading 2" whatever the language Word shows it in. */
    private static final Pattern WORD_HEADING = Pattern.compile("(?i)heading\\s*([1-9])");
    /** Writer's heading styles' names, the same in every language: "Heading_20_2" is shown "Heading 2", "Titre 2"… */
    private static final Pattern WRITER_HEADING = Pattern.compile("Heading_20_([1-9])");

    private OfficeText() {}

    /** A Word document's text. */
    static String ofDocx(byte[] file) {
        Map<String, byte[]> parts = parts(file, Set.of(WORD_DOCUMENT, WORD_STYLES));
        byte[] document = parts.get(WORD_DOCUMENT);
        if (document == null) throw new JTestsException(Said.of("documents.unreadable"));
        try {
            Map<String, Integer> headings = parts.containsKey(WORD_STYLES) ? wordHeadings(parts.get(WORD_STYLES)) : Map.of();
            return tidy(wordText(document, headings));
        } catch (XMLStreamException broken) {
            throw new JTestsException(Said.of("documents.unreadable"));
        }
    }

    /** A Writer document's text. */
    static String ofOdt(byte[] file) {
        Map<String, byte[]> parts = parts(file, Set.of(WRITER_CONTENT, WRITER_STYLES));
        byte[] content = parts.get(WRITER_CONTENT);
        if (content == null) throw new JTestsException(Said.of("documents.unreadable"));
        try {
            Map<String, WriterStyle> styles = new HashMap<>();
            if (parts.containsKey(WRITER_STYLES)) writerStyles(parts.get(WRITER_STYLES), styles);
            writerStyles(content, styles);
            return tidy(writerText(content, styles));
        } catch (XMLStreamException broken) {
            throw new JTestsException(Said.of("documents.unreadable"));
        }
    }

    /** The archive's entries asked for, each unpacked within {@link #MOST_PART_BYTES}; refused for what is no zip. */
    private static Map<String, byte[]> parts(byte[] file, Set<String> names) {
        Map<String, byte[]> parts = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
            ZipEntry entry;
            int seen = 0;
            while ((entry = zip.getNextEntry()) != null && seen++ < MOST_ENTRIES && parts.size() < names.size()) {
                if (!names.contains(entry.getName())) continue;
                byte[] part = zip.readNBytes(MOST_PART_BYTES + 1);
                if (part.length > MOST_PART_BYTES) throw new JTestsException(Said.of("documents.tooLong", DocumentText.MOST_CHARS / 1_000_000));
                parts.put(entry.getName(), part);
            }
        } catch (IOException | IllegalArgumentException notAZip) {
            throw new JTestsException(Said.of("documents.unreadable"));
        }
        if (parts.isEmpty()) throw new JTestsException(Said.of("documents.unreadable"));
        return parts;
    }

    private static XMLStreamReader reader(byte[] xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        return factory.createXMLStreamReader(new ByteArrayInputStream(xml));
    }

    /** Word's heading styles' levels, by their ids: from their names ("heading 2") or their outline level; 0 the title. */
    private static Map<String, Integer> wordHeadings(byte[] styles) throws XMLStreamException {
        Map<String, Integer> headings = new HashMap<>();
        XMLStreamReader xml = reader(styles);
        String style = null;
        while (xml.hasNext()) {
            if (xml.next() != XMLStreamConstants.START_ELEMENT || !W.equals(xml.getNamespaceURI())) continue;
            switch (xml.getLocalName()) {
                case "style" -> style = xml.getAttributeValue(W, "styleId");
                case "name" -> {
                    Matcher heading = WORD_HEADING.matcher(value(xml));
                    if (style != null && heading.matches()) headings.put(style, Integer.parseInt(heading.group(1)));
                    else if (style != null && "title".equalsIgnoreCase(value(xml))) headings.put(style, 0);
                }
                case "outlineLvl" -> {
                    Integer level = level(value(xml));
                    if (style != null && level != null) headings.putIfAbsent(style, level);
                }
                default -> { }
            }
        }
        return headings;
    }

    /**
     * A Word document's body: a paragraph a block, a heading as its style says, a list item as an item, a table a row a
     * line. Left out: hidden runs ({@code w:vanish}), deleted and moved-from revisions, field codes, and the fallback a
     * newer element carries for older Words (its text is there twice otherwise).
     */
    private static String wordText(byte[] document, Map<String, Integer> headings) throws XMLStreamException {
        XMLStreamReader xml = reader(document);
        StringBuilder out = new StringBuilder();
        Deque<StringBuilder> paragraphs = new ArrayDeque<>();
        int skipped = 0;
        boolean hiddenRun = false;
        int heading = -1;
        boolean item = false;
        int cells = 0;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String name = xml.getLocalName();
                boolean word = W.equals(xml.getNamespaceURI());
                if (skipped > 0 || (word && Set.of("del", "moveFrom", "instrText", "delText", "commentReference").contains(name))
                        || (MC.equals(xml.getNamespaceURI()) && "Fallback".equals(name))) {
                    skipped++;
                    continue;
                }
                if (!word) continue;
                switch (name) {
                    case "p" -> {
                        paragraphs.push(new StringBuilder());
                        heading = -1;
                        item = false;
                    }
                    case "pStyle" -> heading = headings.getOrDefault(value(xml), heading);
                    case "outlineLvl" -> {
                        Integer level = level(value(xml));
                        if (level != null) heading = level;
                    }
                    case "numPr" -> item = true;
                    case "r" -> hiddenRun = false;
                    case "vanish" -> hiddenRun = isOn(value(xml));
                    case "t" -> {
                        String text = xml.getElementText();
                        if (!hiddenRun && !paragraphs.isEmpty()) paragraphs.peek().append(text);
                    }
                    case "tab" -> {
                        if (!paragraphs.isEmpty()) paragraphs.peek().append(' ');
                    }
                    case "br", "cr" -> {
                        if (!paragraphs.isEmpty()) paragraphs.peek().append('\n');
                    }
                    case "tbl" -> blankLine(out);
                    case "tr" -> cells = 0;
                    case "tc" -> {
                        if (cells++ > 0) out.append(" | ");
                    }
                    default -> { }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (skipped > 0) {
                    skipped--;
                    continue;
                }
                if (!W.equals(xml.getNamespaceURI())) continue;
                switch (xml.getLocalName()) {
                    case "p" -> {
                        String text = paragraphs.pop().toString().strip();
                        if (text.isEmpty()) continue;
                        if (cells > 0) out.append(text.replace('\n', ' ')).append(' ');
                        else block(out, heading >= 0 ? "#".repeat(Math.min(heading + 1, 6)) + " " + text.replace('\n', ' ') : item ? "- " + text : text);
                    }
                    case "tr" -> {
                        out.append("\n\n");
                        cells = 0;
                    }
                    default -> { }
                }
            }
        }
        return out.toString();
    }

    /**
     * A Writer style: the one it is based on, the outline level it gives a paragraph, whether its text is not shown.
     * A paragraph's style is often an automatic one based on "Heading 1" or "Title": what it is comes from that chain.
     */
    private record WriterStyle(String parent, Integer outline, boolean hidden) {}

    /** Writer's styles, by their names, added to those read before (a document's own styles over its templates'). */
    private static void writerStyles(byte[] xmlFile, Map<String, WriterStyle> styles) throws XMLStreamException {
        XMLStreamReader xml = reader(xmlFile);
        String name = null;
        while (xml.hasNext()) {
            if (xml.next() != XMLStreamConstants.START_ELEMENT || !STYLE.equals(xml.getNamespaceURI())) continue;
            if ("style".equals(xml.getLocalName())) {
                name = xml.getAttributeValue(STYLE, "name");
                if (name != null) styles.put(name, new WriterStyle(xml.getAttributeValue(STYLE, "parent-style-name"),
                        level(xml.getAttributeValue(STYLE, "default-outline-level")), false));
            } else if ("text-properties".equals(xml.getLocalName()) && name != null && "none".equals(xml.getAttributeValue(TEXT, "display"))) {
                WriterStyle style = styles.get(name);
                styles.put(name, new WriterStyle(style.parent(), style.outline(), true));
            }
        }
    }

    /** What a Writer paragraph style makes of its text: 0 the title, a heading's level, or null for body text. */
    private static Integer writerLevel(String styleName, Map<String, WriterStyle> styles) {
        String name = styleName;
        for (int depth = 0; name != null && depth < 20; depth++) {
            if ("Title".equals(name)) return 0;
            Matcher heading = WRITER_HEADING.matcher(name);
            if (heading.matches()) return Integer.parseInt(heading.group(1));
            WriterStyle style = styles.get(name);
            if (style == null) return null;
            // an outline level counted from 0 by level(): Writer's count from 1
            if (style.outline() != null) return style.outline() - 1;
            name = style.parent();
        }
        return null;
    }

    /** Whether a Writer style, or one it is based on, hides its text. */
    private static boolean writerHides(String styleName, Map<String, WriterStyle> styles) {
        String name = styleName;
        for (int depth = 0; name != null && depth < 20; depth++) {
            WriterStyle style = styles.get(name);
            if (style == null) return false;
            if (style.hidden()) return true;
            name = style.parent();
        }
        return false;
    }

    /**
     * A Writer document's body: a heading by its outline level, a paragraph a block, a list item as an item, a table a
     * row a line. Left out: the tracked changes' deleted text, comments, notes, hidden text and sections, the text of
     * a style that hides it, a drawing's title and description.
     */
    private static String writerText(byte[] content, Map<String, WriterStyle> styles) throws XMLStreamException {
        XMLStreamReader xml = reader(content);
        StringBuilder out = new StringBuilder();
        Deque<StringBuilder> paragraphs = new ArrayDeque<>();
        Deque<String> kinds = new ArrayDeque<>();
        boolean inBody = false;
        int skipped = 0;
        int items = 0;
        int cells = 0;
        int tables = 0;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String space = xml.getNamespaceURI();
                String name = xml.getLocalName();
                if (OFFICE.equals(space) && "text".equals(name)) inBody = true;
                if (!inBody) continue;
                if (skipped > 0 || skipsWriter(space, name, xml, styles)) {
                    skipped++;
                    continue;
                }
                if (TEXT.equals(space)) {
                    switch (name) {
                        case "h" -> {
                            // Writer's outline levels count from 1; a level below the title's
                            Integer level = level(xml.getAttributeValue(TEXT, "outline-level"));
                            paragraphs.push(new StringBuilder());
                            kinds.push("#".repeat(level == null ? 2 : Math.clamp(level, 2, 6)) + " ");
                        }
                        case "p" -> {
                            Integer level = writerLevel(xml.getAttributeValue(TEXT, "style-name"), styles);
                            paragraphs.push(new StringBuilder());
                            kinds.push(level != null ? "#".repeat(Math.clamp(level + 1, 1, 6)) + " " : items > 0 ? "- " : "");
                        }
                        case "list-item" -> items++;
                        case "s" -> {
                            if (!paragraphs.isEmpty()) paragraphs.peek().append(' ');
                        }
                        case "tab" -> {
                            if (!paragraphs.isEmpty()) paragraphs.peek().append(' ');
                        }
                        case "line-break" -> {
                            if (!paragraphs.isEmpty()) paragraphs.peek().append('\n');
                        }
                        default -> { }
                    }
                } else if (TABLE.equals(space)) {
                    switch (name) {
                        case "table" -> {
                            blankLine(out);
                            tables++;
                        }
                        case "table-row" -> cells = 0;
                        case "table-cell" -> {
                            if (cells++ > 0) out.append(" | ");
                        }
                        default -> { }
                    }
                }
            } else if (event == XMLStreamConstants.CHARACTERS) {
                if (inBody && skipped == 0 && !paragraphs.isEmpty()) paragraphs.peek().append(xml.getText());
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (!inBody) continue;
                if (skipped > 0) {
                    skipped--;
                    continue;
                }
                String space = xml.getNamespaceURI();
                String name = xml.getLocalName();
                if (OFFICE.equals(space) && "text".equals(name)) inBody = false;
                else if (TEXT.equals(space) && ("h".equals(name) || "p".equals(name))) {
                    String text = paragraphs.pop().toString().strip();
                    String kind = kinds.pop();
                    if (text.isEmpty()) continue;
                    if (tables > 0) out.append(text.replace('\n', ' ')).append(' ');
                    else block(out, kind + (kind.startsWith("#") ? text.replace('\n', ' ') : text));
                } else if (TEXT.equals(space) && "list-item".equals(name)) items--;
                else if (TABLE.equals(space) && "table-row".equals(name)) out.append("\n\n");
                else if (TABLE.equals(space) && "table".equals(name)) tables--;
            }
        }
        return out.toString();
    }

    /** Whether a Writer element's text is not the reader's: changes, comments, notes, hidden parts, drawings' labels. */
    private static boolean skipsWriter(String space, String name, XMLStreamReader xml, Map<String, WriterStyle> styles) {
        if (TEXT.equals(space) && Set.of("tracked-changes", "note", "hidden-text", "hidden-paragraph", "deletion").contains(name)) return true;
        if (OFFICE.equals(space) && "annotation".equals(name)) return true;
        if (SVG.equals(space) && ("title".equals(name) || "desc".equals(name))) return true;
        if (TEXT.equals(space) && "section".equals(name) && "none".equals(xml.getAttributeValue(TEXT, "display"))) return true;
        String style = xml.getAttributeValue(TEXT, "style-name");
        return style != null && writerHides(style, styles);
    }

    /** A paragraph as a block of its own, a blank line before it. */
    private static void block(StringBuilder out, String text) {
        if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') out.append('\n');
        out.append('\n').append(text).append('\n');
    }

    /** A blank line, a table's rows apart from what comes before them. */
    private static void blankLine(StringBuilder out) {
        int length = out.length();
        if (length == 0 || (length >= 2 && out.charAt(length - 1) == '\n' && out.charAt(length - 2) == '\n')) return;
        out.append(out.charAt(length - 1) == '\n' ? "\n" : "\n\n");
    }

    /** An element's {@code w:val}, or empty. */
    private static String value(XMLStreamReader xml) {
        String value = xml.getAttributeValue(W, "val");
        return value == null ? "" : value;
    }

    /** A toggle Word writes with no value, or "true", "1", "on"; off for "false", "0", "off". */
    private static boolean isOn(String value) {
        return !Set.of("false", "0", "off").contains(value.toLowerCase(Locale.ROOT));
    }

    /** An outline level plus one — a heading's level from Word's, which counts from 0 —: null for body text or nothing. */
    private static Integer level(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            int level = Integer.parseInt(value.strip());
            // Word's outline levels count from 0, and 9 means body text
            return level >= 9 ? null : level + 1;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** At most one blank line between two blocks, a line's spaces as one. */
    private static String tidy(String text) {
        return text.replaceAll("[ \\t\\x0B\\f\\u00A0]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").strip();
    }
}
