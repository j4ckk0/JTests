package org.jtools.jtests.core.document;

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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.prompt.Passages;
import org.jtools.jtests.core.prompt.Passages.Passage;

/**
 * A document a suite is proposed from — a user manual, a specification — read as its sections, each under its
 * headings: a text, Markdown, or an HTML page saved from a browser. Its text only: an HTML page's scripts, styles and
 * hidden parts are dropped, nothing it links to is fetched, nothing in it is run.
 */
public final class DocumentText {

    /** The files read, by their extension. */
    public static final List<String> EXTENSIONS = List.of("txt", "md", "markdown", "html", "htm");
    /** The longest document read: a manual of some hundred pages. */
    public static final int MOST_CHARS = 2_000_000;

    private static final Pattern DROPPED = Pattern.compile(
            "(?is)<!--.*?-->|<(script|style|head|template|noscript|svg|nav|footer)\\b[^>]*>.*?</\\1\\s*>");
    /** An opening tag, its attributes whole: a quoted value is read at once, so a long tag costs no deep recursion. */
    private static final Pattern OPENING = Pattern.compile("(?i)<([a-z][a-z0-9]*)\\b((?:[^>\"']++|\"[^\"]*+\"|'[^']*+')*+)>");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*+\"|'[^']*+'");
    /** The attribute hidden, once quoted values are out: never a class or a title that says it. */
    private static final Pattern HIDDEN = Pattern.compile("(?i)\\shidden(?=[\\s/=]|$)");
    private static final Pattern HEADING = Pattern.compile("(?is)<h([1-6])\\b[^>]*>(.*?)</h\\1\\s*>");
    private static final Pattern ITEM = Pattern.compile("(?i)<li\\b[^>]*>");
    private static final Pattern BREAK = Pattern.compile("(?i)</?(p|div|br|tr|table|ul|ol|section|article|main|dl|dt|dd|blockquote|pre|header|aside|figure)\\b[^>]*>");
    private static final Pattern CELL = Pattern.compile("(?i)</?(td|th)\\b[^>]*>");
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z]{2,8});");

    private DocumentText() {}

    /** The document's sections, read as its file's extension says; refused for another kind of file, an empty one, a too long one. */
    public static List<Passage> sections(String fileName, String content) {
        String extension = extension(fileName);
        if (!EXTENSIONS.contains(extension)) throw new JTestsException(Said.of("documents.format", String.join(", ", EXTENSIONS)));
        if (content == null || content.isBlank()) throw new JTestsException(Said.of("documents.empty"));
        if (content.length() > MOST_CHARS) throw new JTestsException(Said.of("documents.tooLong", MOST_CHARS / 1_000_000));
        String markdown = extension.startsWith("htm") ? markdownOf(content) : content;
        List<Passage> sections = Passages.ofMarkdown(markdown).stream().filter(section -> !section.text().isBlank()).toList();
        if (sections.isEmpty()) throw new JTestsException(Said.of("documents.empty"));
        return sections;
    }

    /** A file's extension, in small letters: {@code md} for {@code Guide.MD}; empty when it has none. */
    static String extension(String fileName) {
        String name = fileName == null ? "" : fileName.strip();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** An HTML page as the Markdown {@link Passages} reads: its headings as headings, its list items as items, its text. */
    static String markdownOf(String html) {
        String text = withoutHidden(DROPPED.matcher(html).replaceAll(" "));
        Matcher heading = HEADING.matcher(text);
        StringBuilder out = new StringBuilder();
        while (heading.find()) {
            String words = TAG.matcher(heading.group(2)).replaceAll(" ").replaceAll("\\s+", " ").strip();
            heading.appendReplacement(out, Matcher.quoteReplacement("\n\n" + "#".repeat(Integer.parseInt(heading.group(1))) + " " + words + "\n\n"));
        }
        heading.appendTail(out);
        text = ITEM.matcher(out).replaceAll("\n- ");
        text = BREAK.matcher(text).replaceAll("\n\n");
        text = CELL.matcher(text).replaceAll(" | ");
        text = TAG.matcher(text).replaceAll("");
        text = entities(text);
        // a line's spaces as one; at most one blank line between two
        return text.replaceAll("[ \\t\\x0B\\f\\u00A0]+", " ").replaceAll(" *\\n *", "\n").replaceAll("\\n{3,}", "\n\n").strip();
    }

    private static String entities(String text) {
        Matcher entity = ENTITY.matcher(text);
        StringBuilder out = new StringBuilder();
        while (entity.find()) {
            String name = entity.group(1);
            String character = switch (name) {
                case "amp" -> "&";
                case "lt" -> "<";
                case "gt" -> ">";
                case "quot" -> "\"";
                case "apos" -> "'";
                case "nbsp" -> " ";
                default -> {
                    try {
                        if (name.startsWith("#x")) yield Character.toString(Integer.parseInt(name.substring(2), 16));
                        if (name.startsWith("#")) yield Character.toString(Integer.parseInt(name.substring(1)));
                    } catch (IllegalArgumentException notACharacter) {
                        // left as it is
                    }
                    yield entity.group();
                }
            };
            entity.appendReplacement(out, Matcher.quoteReplacement(character));
        }
        entity.appendTail(out);
        return out.toString();
    }

    /** The HTML without its hidden elements: each to its first closing tag of the same name; a void one, its tag alone. */
    static String withoutHidden(String html) {
        StringBuilder out = new StringBuilder();
        Matcher tag = OPENING.matcher(html);
        int from = 0;
        while (tag.find(from)) {
            if (!HIDDEN.matcher(QUOTED.matcher(tag.group(2)).replaceAll(" ")).find()) {
                out.append(html, from, tag.end());
                from = tag.end();
                continue;
            }
            Matcher closing = Pattern.compile("(?i)</" + Pattern.quote(tag.group(1)) + "\\s*>").matcher(html);
            out.append(html, from, tag.start()).append(' ');
            from = closing.find(tag.end()) ? closing.end() : tag.end();
        }
        return out.append(html, from, html.length()).toString();
    }
}
