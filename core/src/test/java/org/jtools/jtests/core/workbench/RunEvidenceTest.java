package org.jtools.jtests.core.workbench;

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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a failed test leaves: scrubbed of the login in every form a trace holds it, then read back. */
class RunEvidenceTest {

    private static final Credentials LOGIN = new Credentials("ann marie", "p\"ss w0rd");

    private static String scrubbed(String text) {
        return new String(RunEvidence.scrub(text.getBytes(StandardCharsets.UTF_8), LOGIN), StandardCharsets.UTF_8);
    }

    @Test
    void scrubsTheLoginInEachFormATraceHoldsIt() {
        assertEquals("typed " + BrowserStep.PASSWORD, scrubbed("typed p\"ss w0rd"));
        assertEquals("{\"value\":\"" + BrowserStep.PASSWORD + "\"}", scrubbed("{\"value\":\"p\\\"ss w0rd\"}"), "escaped in JSON");
        assertEquals("user=" + BrowserStep.USERNAME + "&q=" + BrowserStep.USERNAME, scrubbed("user=ann+marie&q=ann%20marie"), "in a form, in an address");
        String basic = Base64.getEncoder().encodeToString("ann marie:p\"ss w0rd".getBytes(StandardCharsets.UTF_8));
        String scrubbedBasic = scrubbed("Authorization: Basic " + basic);
        assertFalse(scrubbedBasic.contains(basic), scrubbedBasic);
        assertEquals(new String(Base64.getDecoder().decode(scrubbedBasic.substring("Authorization: Basic ".length())), StandardCharsets.UTF_8),
                BrowserStep.USERNAME + ":" + BrowserStep.PASSWORD, "a Basic authorization still decodes, to the placeholders");
        String alone = Base64.getEncoder().encodeToString("p\"ss w0rd".getBytes(StandardCharsets.UTF_8));
        assertEquals("token " + BrowserStep.PASSWORD, scrubbed("token " + alone), "in base64");
        assertEquals("Welcome, " + BrowserStep.USERNAME, scrubbed("Welcome, ann marie"));
        Credentials bang = new Credentials("ann", "P@ss w0rd!(1)");
        assertEquals("q=" + BrowserStep.PASSWORD, new String(RunEvidence.scrub("q=P%40ss%20w0rd!(1)".getBytes(StandardCharsets.UTF_8), bang),
                StandardCharsets.UTF_8), "as a page's script encodes it, encodeURIComponent");
        assertEquals("q=" + BrowserStep.PASSWORD, new String(RunEvidence.scrub("q=P%40ss+w0rd%21%281%29".getBytes(StandardCharsets.UTF_8), bang),
                StandardCharsets.UTF_8), "as a form sends it");
        byte[] untouched = "nothing of the login".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(untouched, RunEvidence.scrub(untouched, LOGIN));
        assertEquals("ab", new String(RunEvidence.scrub("ab".getBytes(StandardCharsets.UTF_8), new Credentials("ab", "cd")), StandardCharsets.UTF_8),
                "too short to scrub, as Credentials.scrub keeps it");
    }

    @Test
    void publishesTheTracesAndLogsScrubbedAndDeletesWhatWasRaw(@TempDir Path run) throws Exception {
        assertEquals(RunEvidence.Recording.NONE, RunEvidence.failure(run, "OrderTea", 5).recording(), "a run from before JTests kept them");
        Path raw = Files.createDirectories(run.resolve(RunEvidence.RAW));
        assertEquals(RunEvidence.Recording.PENDING, RunEvidence.failure(run, "OrderTea", 5).recording(), "a run under way");
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("trace.trace", "{\"type\":\"before\",\"params\":{\"value\":\"ann marie\"}}");
        entries.put("resources/0123abcd.html", "<p>Welcome, ann marie</p>");
        // a screenshot whose bytes happen to spell the login: copied as it is, or the picture would be spoilt
        entries.put("resources/4567cdef.jpeg", "\u00ff\u00d8\u00ffann marie");
        Files.write(raw.resolve("OrderTea-trace.zip"), zip(entries));
        Files.writeString(raw.resolve("OrderTea-browser.log"), String.join("\n",
                "5\tpage.url\thttps://shop.example/orders?user=ann+marie",
                "5\tpage.title\tOrders",
                "3\tconsole.error\tUncaught TypeError: x is null\\n    at app.js:4",
                "4\tresponse.500\tPOST https://shop.example/orders",
                "4\tconsole.error\t" + "x".repeat(1995) + "ann marie, and on",
                "a line of another form"));
        // a trace the browser was still recording when the run was killed
        Files.writeString(Files.createDirectories(raw.resolve(TestEnvironment.TRACES_IN_PROGRESS)).resolve("trace.network"), "ann marie");

        RunEvidence.publish(run, LOGIN);

        assertFalse(Files.exists(raw), "nothing raw is left");
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(Files.readAllBytes(run.resolve("OrderTea-trace.zip"))))) {
            ZipEntry first = zip.getNextEntry();
            assertEquals("trace.trace", first.getName());
            assertEquals("{\"type\":\"before\",\"params\":{\"value\":\"" + BrowserStep.USERNAME + "\"}}", new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            assertEquals("resources/0123abcd.html", zip.getNextEntry().getName(), "a resource keeps its name: the trace finds it by its hash");
            assertEquals("<p>Welcome, " + BrowserStep.USERNAME + "</p>", new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            assertEquals("resources/4567cdef.jpeg", zip.getNextEntry().getName());
            assertTrue(new String(zip.readAllBytes(), StandardCharsets.ISO_8859_1).endsWith("ann marie"), "a picture is copied as it is");
        }

        RunEvidence.Failure failure = RunEvidence.failure(run, "OrderTea", 5);
        assertEquals("https://shop.example/orders?user=" + BrowserStep.USERNAME, failure.pageUrl());
        assertEquals("Orders", failure.pageTitle());
        assertEquals("OrderTea-trace.zip", failure.trace());
        assertNull(failure.screenshot(), "none was taken");
        assertEquals(RunEvidence.Recording.KEPT, failure.recording());
        assertEquals(List.of(new RunEvidence.Told(3, "console.error", "Uncaught TypeError: x is null\n    at app.js:4"),
                new RunEvidence.Told(4, "response.500", "POST https://shop.example/orders"),
                new RunEvidence.Told(4, "console.error", ("x".repeat(1995) + BrowserStep.USERNAME).substring(0, RunEvidence.LONGEST_TOLD) + "…")), failure.told(),
                "a long line cut once the login is scrubbed from it: no part of the login left");

        RunEvidence.publish(run, LOGIN);   // once more: nothing left to do
        assertTrue(Files.exists(run.resolve("OrderTea-trace.zip")));

        RunRecord record = new RunRecord("20261222-100000-ab12", "shop", "OrderTea, Handwritten", "chromium", List.of("OrderTea", "Handwritten"),
                RunStatus.FAILED, "", "", "", Said.NOTHING, List.of(
                new TestResult("OrderTea", "step05", "5. Save it", TestOutcome.FAILED, 10, "failed", null),
                new TestResult("Handwritten", "ordersAreShown", "ordersAreShown()", TestOutcome.FAILED, 10, "failed", null)), List.of());
        assertEquals(List.of("OrderTea"), List.copyOf(RunEvidence.failures(run, record).keySet()), "a test written by hand has no step to show it under");
    }

    @Test
    void deletesWhatRunsThatNeverEndedLeftRaw(@TempDir Path runs) throws Exception {
        Path unended = Files.createDirectories(runs.resolve("20261222-100000-ab12").resolve(RunEvidence.RAW));
        Files.writeString(unended.resolve("OrderTea-browser.log"), "5\tpage.title\tWelcome, ann marie");
        Files.writeString(runs.resolve("20261222-100000-ab12").resolve("OrderTea-step-5.png"), "a picture");
        RunEvidence.deleteUnended(runs);
        assertFalse(Files.exists(unended));
        assertTrue(Files.exists(runs.resolve("20261222-100000-ab12").resolve("OrderTea-step-5.png")), "the rest of the run stays");
    }

    private static byte[] zip(Map<String, String> entries) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                // a picture's bytes as they are, each character one byte
                zip.write(entry.getValue().getBytes(entry.getKey().endsWith(".jpeg") ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
