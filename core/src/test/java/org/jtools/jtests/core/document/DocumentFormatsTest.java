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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.prompt.Passages.Passage;
import org.junit.jupiter.api.Test;

/** A document as Word, LibreOffice Writer or PDF makes it: its headings, its text, and never what a reader does not see. */
class DocumentFormatsTest {

    private static final String W = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
            + " xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\"";

    @Test
    void readsAWordDocumentsHeadingsItemsAndTablesButNotItsHiddenDeletedOrDoubledText() throws IOException {
        String styles = "<w:styles " + W + "><w:style w:styleId=\"Titre1\"><w:name w:val=\"heading 1\"/></w:style>"
                + "<w:style w:styleId=\"Titre2\"><w:name w:val=\"Heading 2\"/></w:style></w:styles>";
        String document = "<w:document " + W + "><w:body>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Titre1\"/></w:pPr><w:r><w:t>Paying</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t xml:space=\"preserve\">Pay with a </w:t></w:r><w:r><w:t>card.</w:t></w:r>"
                + "<w:r><w:rPr><w:vanish/></w:rPr><w:t>internal note</w:t></w:r>"
                + "<w:del w:id=\"1\"><w:r><w:delText>Pay in cash.</w:delText></w:r></w:del>"
                + "<w:ins w:id=\"2\"><w:r><w:t> Refunds take 3 days.</w:t></w:r></w:ins>"
                + "<w:r><w:fldChar w:fldCharType=\"begin\"/></w:r><w:r><w:instrText>HYPERLINK secret</w:instrText></w:r></w:p>"
                + "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"0\"/></w:numPr></w:pPr><w:r><w:t>Card</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Titre2\"/></w:pPr><w:r><w:t>Limits</w:t></w:r></w:p>"
                + "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>Amount</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>1 to 5000</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
                + "<w:p><w:r><mc:AlternateContent><mc:Choice><w:t>Shown once</w:t></mc:Choice><mc:Fallback><w:t>Shown twice</w:t></mc:Fallback></mc:AlternateContent></w:r></w:p>"
                + "<w:p><w:r><w:rPr><w:vanish w:val=\"false\"/></w:rPr><w:t>Not hidden</w:t></w:r></w:p>"
                + "</w:body></w:document>";
        String text = DocumentText.markdown("Manual.DOCX", zip(Map.of("word/document.xml", document, "word/styles.xml", styles)));
        assertEquals("""
                ## Paying

                Pay with a card. Refunds take 3 days.

                - Card

                ### Limits

                Amount | 1 to 5000

                Shown once

                Not hidden""", text);
        List<Passage> sections = DocumentText.sections(text);
        assertEquals(List.of("Paying", "Paying", "Paying › Limits", "Paying › Limits", "Paying › Limits"), sections.stream().map(Passage::heading).toList());
    }

    @Test
    void readsAWriterDocumentButNotItsChangesCommentsNotesNorHiddenText() throws IOException {
        String content = "<office:document-content xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                + " xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" xmlns:table=\"urn:oasis:names:tc:opendocument:xmlns:table:1.0\""
                + " xmlns:style=\"urn:oasis:names:tc:opendocument:xmlns:style:1.0\">"
                + "<office:automatic-styles><style:style style:name=\"T1\"><style:text-properties text:display=\"none\"/></style:style></office:automatic-styles>"
                + "<office:body><office:text>"
                + "<text:tracked-changes><text:changed-region><text:deletion><text:p>Pay in cash.</text:p></text:deletion></text:changed-region></text:tracked-changes>"
                + "<text:h text:outline-level=\"1\">Paiement</text:h>"
                + "<text:p>Payer<text:s/>par carte.<text:span text:style-name=\"T1\">note interne</text:span>"
                + "<office:annotation><text:p>À revoir</text:p></office:annotation>"
                + "<text:note><text:note-body><text:p>Une note</text:p></text:note-body></text:note></text:p>"
                + "<text:list><text:list-item><text:p>Carte</text:p></text:list-item></text:list>"
                + "<text:h text:outline-level=\"2\">Limites</text:h>"
                + "<table:table><table:table-row><table:table-cell><text:p>Montant</text:p></table:table-cell>"
                + "<table:table-cell><text:p>1 à 5000</text:p></table:table-cell></table:table-row></table:table>"
                + "<text:section text:display=\"none\"><text:p>Section cachée</text:p></text:section>"
                + "</office:text></office:body></office:document-content>";
        String text = DocumentText.markdown("Manuel.odt", zip(Map.of("mimetype", "application/vnd.oasis.opendocument.text", "content.xml", content)));
        assertEquals("""
                ## Paiement

                Payer par carte.

                - Carte

                ### Limites

                Montant | 1 à 5000""", text);
    }

    @Test
    void readsAWriterParagraphAsAHeadingOrTheTitleByTheStyleItIsBasedOn() throws IOException {
        String styles = "<office:document-styles xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                + " xmlns:style=\"urn:oasis:names:tc:opendocument:xmlns:style:1.0\"><office:styles>"
                + "<style:style style:name=\"Chapter\" style:default-outline-level=\"1\"/></office:styles></office:document-styles>";
        String content = "<office:document-content xmlns:office=\"urn:oasis:names:tc:opendocument:xmlns:office:1.0\""
                + " xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" xmlns:style=\"urn:oasis:names:tc:opendocument:xmlns:style:1.0\">"
                + "<office:automatic-styles><style:style style:name=\"P1\" style:parent-style-name=\"Title\"/>"
                + "<style:style style:name=\"P2\" style:parent-style-name=\"Heading_20_2\"/></office:automatic-styles>"
                + "<office:body><office:text><text:p text:style-name=\"P1\">Manuel</text:p><text:p text:style-name=\"Chapter\">Paiement</text:p>"
                + "<text:p text:style-name=\"P2\">Cartes</text:p><text:p>Payer par carte.</text:p></office:text></office:body></office:document-content>";
        assertEquals("# Manuel\n\n## Paiement\n\n### Cartes\n\nPayer par carte.",
                DocumentText.markdown("Manuel.odt", zip(Map.of("content.xml", content, "styles.xml", styles))));
    }

    @Test
    void putsAPdfBookmarkOnTheLineThatSaysItsTitle() {
        assertEquals("Draft\n\n## Paying\n\nPay with a card.\n\n## Refunds\n\nThey take 3 days.",
                PdfText.placed("Draft\nPaying\nPay with a card.\n  REFUNDS \nThey take 3 days.", List.of("## Paying", "## Refunds")));
        assertEquals("## Elsewhere\n\nPay with a card.", PdfText.placed("Pay with a card.", List.of("## Elsewhere")));
    }

    @Test
    void refusesAnArchiveThatIsNoDocumentOrUnpacksTooLarge() throws IOException {
        assertEquals("documents.unreadable", refusal("Manual.docx", "not a zip".getBytes(StandardCharsets.UTF_8)));
        assertEquals("documents.unreadable", refusal("Manual.docx", zip(Map.of("other.xml", "<x/>"))));
        assertEquals("documents.unreadable", refusal("Manual.docx", zip(Map.of("word/document.xml", "<w:document " + W + "><w:body>"))));
        assertEquals("documents.unreadable", refusal("Manual.odt", zip(Map.of("content.xml",
                "<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><office:document-content>&e;</office:document-content>"))));
        // a part that unpacks past the limit: a few kilobytes of zeroes in the zip
        ByteArrayOutputStream bomb = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bomb)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            byte[] zeroes = new byte[1_000_000];
            for (int i = 0; i <= OfficeText.MOST_PART_BYTES / zeroes.length; i++) zip.write(zeroes);
            zip.closeEntry();
        }
        assertTrue(bomb.size() < 1_000_000);
        assertEquals("documents.tooLong", refusal("Manual.docx", bomb.toByteArray()));
    }

    @Test
    void readsAPdfUnderItsBookmarksOrItsPages() throws IOException {
        String text = DocumentText.markdown("Manual.pdf", pdf(true, List.of("Pay with a card.", "Refunds take 3 days.")));
        assertEquals(List.of("Paying", "Paying › Refunds"), DocumentText.sections(text).stream().map(Passage::heading).toList());
        assertTrue(text.contains("Pay with a card.") && text.contains("Refunds take 3 days."), text);

        String pages = DocumentText.markdown("Manual.pdf", pdf(false, List.of("Pay with a card.", "Refunds take 3 days.")));
        assertEquals(List.of("Page 1", "Page 2"), DocumentText.sections(pages).stream().map(Passage::heading).toList());
    }

    @Test
    void refusesAPdfWithNoTextOneLockedAndOneWhoseAuthorForbidsCopying() throws IOException {
        assertEquals("documents.pdfNoText", refusal("Scan.pdf", pdf(false, List.of(""))));
        assertEquals("documents.pdfLocked", refusal("Locked.pdf", protectedPdf("open sesame", true)));
        assertEquals("documents.pdfNoCopy", refusal("NoCopy.pdf", protectedPdf("", false)));
        assertFalse(DocumentText.markdown("Allowed.pdf", protectedPdf("", true)).isBlank(), "a PDF only its owner may change is read");
    }

    private static String refusal(String fileName, byte[] file) {
        return assertThrows(JTestsException.class, () -> DocumentText.markdown(fileName, file)).said().key();
    }

    private static byte[] zip(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> entry : new LinkedHashMap<>(entries).entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /** A PDF a page a text, bookmarked "Paying", then "Refunds" under it, when asked. */
    private static byte[] pdf(boolean bookmarked, List<String> pages) throws IOException {
        try (PDDocument pdf = new PDDocument()) {
            for (String text : pages) {
                PDPage page = new PDPage();
                pdf.addPage(page);
                if (text.isEmpty()) continue;
                try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText(text);
                    content.endText();
                }
            }
            if (bookmarked) {
                PDDocumentOutline outline = new PDDocumentOutline();
                PDOutlineItem paying = item("Paying", pdf.getPage(0));
                paying.addLast(item("Refunds", pdf.getPage(1)));
                outline.addLast(paying);
                pdf.getDocumentCatalog().setDocumentOutline(outline);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            pdf.save(out);
            return out.toByteArray();
        }
    }

    private static PDOutlineItem item(String title, PDPage page) {
        PDOutlineItem item = new PDOutlineItem();
        item.setTitle(title);
        PDPageFitDestination destination = new PDPageFitDestination();
        destination.setPage(page);
        item.setDestination(destination);
        return item;
    }

    private static byte[] protectedPdf(String userPassword, boolean copyAllowed) throws IOException {
        try (PDDocument pdf = org.apache.pdfbox.Loader.loadPDF(pdf(false, List.of("Pay with a card.")))) {
            AccessPermission permissions = new AccessPermission();
            permissions.setCanExtractContent(copyAllowed);
            StandardProtectionPolicy policy = new StandardProtectionPolicy("owner secret", userPassword, permissions);
            policy.setEncryptionKeyLength(128);
            pdf.protect(policy);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            pdf.save(out);
            return out.toByteArray();
        }
    }
}
