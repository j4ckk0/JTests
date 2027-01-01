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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.apache.fontbox.FontBoxFont;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.CIDFontMapping;
import org.apache.pdfbox.pdmodel.font.FontMapper;
import org.apache.pdfbox.pdmodel.font.FontMapping;
import org.apache.pdfbox.pdmodel.font.FontMappers;
import org.apache.pdfbox.pdmodel.font.PDCIDSystemInfo;
import org.apache.pdfbox.pdmodel.font.PDFontDescriptor;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The text of a PDF, with Apache PDFBox, as the Markdown {@code Passages} reads: a heading for each of its bookmarks,
 * on the line of the page it leads to that says its title (else before that page), or a heading for each page when it
 * has none — each a level below the title's, which names no section — and its paragraphs apart. Its text only: nothing in it is run, no
 * form is filled, no font of this computer is looked for.
 */
final class PdfText {

    /** The font PDFBox carries: a page's text is read without the computer's fonts, never scanned nor cached. */
    private static final String LAST_RESORT = "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";
    /** PDFBox's own loggers, kept so that their level holds: their warnings may quote a document's words. */
    private static final List<Logger> QUIET = List.of(Logger.getLogger("org.apache.pdfbox"), Logger.getLogger("org.apache.fontbox"));

    static {
        QUIET.forEach(logger -> logger.setLevel(Level.SEVERE));
        FontMappers.set(new CarriedFontOnly());
    }

    private PdfText() {}

    /** A PDF's text; refused when it is locked by a password, forbids copying its text, or holds no text at all. */
    static String of(byte[] file) {
        try (PDDocument pdf = Loader.loadPDF(file)) {
            if (!pdf.getCurrentAccessPermission().canExtractContent()) throw new JTestsException(Said.of("documents.pdfNoCopy"));
            Map<Integer, List<String>> headings = bookmarks(pdf);
            PDFTextStripper stripper = new PDFTextStripper();
            // a blank line after each paragraph PDFBox sees: the lines of one are joined, two are apart
            stripper.setParagraphEnd(System.lineSeparator());
            StringBuilder out = new StringBuilder();
            boolean anyText = false;
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).strip();
                anyText |= !text.isBlank();
                if (headings.isEmpty()) out.append("\n\n## Page ").append(page).append("\n\n").append(text);
                else out.append("\n\n").append(placed(text, headings.getOrDefault(page, List.of())));
                if (out.length() > DocumentText.MOST_CHARS) throw new JTestsException(Said.of("documents.tooLong", DocumentText.MOST_CHARS / 1_000_000));
            }
            if (!anyText) throw new JTestsException(Said.of("documents.pdfNoText"));
            // a bullet a list item, as Markdown writes it
            return out.toString().replaceAll("[ \\t\\x0B\\f\\u00A0]+", " ").replaceAll("(?m)^ ?[•◦▪‣] ?", "- ")
                    .replaceAll("\\n{3,}", "\n\n").strip();
        } catch (InvalidPasswordException locked) {
            throw new JTestsException(Said.of("documents.pdfLocked"));
        } catch (IOException | RuntimeException broken) {
            if (broken instanceof JTestsException refused) throw refused;
            throw new JTestsException(Said.of("documents.unreadable"));
        }
    }

    /**
     * A page's text, each of its bookmarks' headings in place of the first line after the one before that says its title;
     * a bookmark no line says, before the page's text.
     */
    static String placed(String page, List<String> headings) {
        List<String> lines = new ArrayList<>(List.of(page.split("\\R", -1)));
        List<String> before = new ArrayList<>();
        int from = 0;
        for (String heading : headings) {
            String title = plain(heading.substring(heading.indexOf(' ') + 1));
            int at = -1;
            for (int line = from; line < lines.size() && at < 0; line++) if (plain(lines.get(line)).equals(title)) at = line;
            if (at < 0) before.add(heading);
            else {
                lines.set(at, "\n" + heading + "\n");
                from = at + 1;
            }
        }
        return (before.isEmpty() ? "" : String.join("\n\n", before) + "\n\n") + String.join("\n", lines);
    }

    private static String plain(String line) {
        return line.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    /** The bookmarks, as Markdown headings by depth, under the page each leads to; none when it has none. */
    private static Map<Integer, List<String>> bookmarks(PDDocument pdf) throws IOException {
        Map<Integer, List<String>> headings = new TreeMap<>();
        if (pdf.getDocumentCatalog().getDocumentOutline() != null) add(pdf, pdf.getDocumentCatalog().getDocumentOutline(), 1, headings);
        return headings;
    }

    private static void add(PDDocument pdf, PDOutlineNode node, int depth, Map<Integer, List<String>> headings) throws IOException {
        for (PDOutlineItem item : node.children()) {
            PDPage page = item.findDestinationPage(pdf);
            String title = item.getTitle() == null ? "" : item.getTitle().replaceAll("\\s+", " ").strip();
            if (page != null && !title.isEmpty() && headings.size() < 10_000) {
                headings.computeIfAbsent(pdf.getPages().indexOf(page) + 1, number -> new ArrayList<>()).add("#".repeat(Math.min(depth + 1, 6)) + " " + title);
            }
            if (depth < 6) add(pdf, item, depth + 1, headings);
        }
    }

    /**
     * Every font a PDF names but does not carry is PDFBox's own: the text is read from the PDF's encodings, which need
     * no font's shapes, and PDFBox's default would scan this computer's fonts and write a cache of them in its home.
     */
    private static final class CarriedFontOnly implements FontMapper {
        private TrueTypeFont font;

        private synchronized TrueTypeFont font() {
            if (font == null) {
                try (InputStream in = PdfText.class.getResourceAsStream(LAST_RESORT)) {
                    if (in == null) throw new IOException(LAST_RESORT + " missing");
                    font = new TTFParser().parse(new RandomAccessReadBuffer(in));
                } catch (IOException missing) {
                    throw new UncheckedIOException(missing);
                }
            }
            return font;
        }

        @Override
        public FontMapping<TrueTypeFont> getTrueTypeFont(String baseFont, PDFontDescriptor descriptor) {
            return new FontMapping<>(font(), true);
        }

        @Override
        public FontMapping<FontBoxFont> getFontBoxFont(String baseFont, PDFontDescriptor descriptor) {
            return new FontMapping<>(font(), true);
        }

        @Override
        public CIDFontMapping getCIDFont(String baseFont, PDFontDescriptor descriptor, PDCIDSystemInfo systemInfo) {
            return new CIDFontMapping(null, font(), true);
        }
    }
}
