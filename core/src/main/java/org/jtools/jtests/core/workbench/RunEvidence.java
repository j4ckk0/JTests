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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * What a run's failed tests leave beside their screenshots: the trace of their steps after the login, for Playwright's
 * Trace Viewer, and what the browser told — the page's address and title when it failed, console errors and
 * warnings, page errors, requests failed or refused. The tests write them as they are into the run's {@value #RAW}
 * folder, which nothing serves; once the run has ended they are scrubbed of the login, in every form a trace may hold
 * it, into the run's folder, and the raw ones deleted.
 */
public final class RunEvidence {

    /** The run folder's subfolder the tests write into: never listed, never served. */
    public static final String RAW = "raw";
    static final String TRACE = TestEnvironment.TRACE, BROWSER_LOG = TestEnvironment.BROWSER_LOG;
    /** The longest a line the browser told is shown: what is past it is cut, once the login is scrubbed. */
    static final int LONGEST_TOLD = 2000;
    /** The kinds of line that say the page when the test failed, rather than something the browser told. */
    static final String PAGE_URL = "page.url", PAGE_TITLE = "page.title";

    private RunEvidence() {}

    /** A line the browser told: during which step, what kind (console.error, page.error, request.failed, response.404), what. */
    public record Told(int step, String kind, String text) {}

    /** Whether a failed test's trace and browser log are there to show: each case says something else to the user. */
    public enum Recording {
        /** Kept, scrubbed: its browser log, and its trace when its steps after the login had begun. */
        KEPT,
        /** Written, but kept only once the run has ended and they are scrubbed: a suite still running. */
        PENDING,
        /** None: a run from before JTests kept them, a test that does not write them, or files not written or not scrubbed. */
        NONE;

        public String jsonName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /**
     * What a failed test left: its step, the names of its screenshot and its trace when it left them (null
     * otherwise), whether its browser log and trace were kept, the page's address and title when it failed (empty
     * when unknown), what the browser told until then.
     */
    public record Failure(String testClass, int step, String screenshot, String trace, Recording recording, String pageUrl, String pageTitle,
                          List<Told> told) {}

    /**
     * Scrubs what the run's tests left in its {@value #RAW} folder into the run's folder, then deletes that folder: a
     * trace's every entry, and the browser's logs. Nothing to do when they left nothing, or were scrubbed already.
     */
    static void publish(Path runFolder, Credentials login) {
        Path raw = runFolder.resolve(RAW);
        if (!Files.isDirectory(raw)) return;
        try (Stream<Path> files = Files.list(raw)) {
            for (Path file : files.toList()) {
                // a trace still being recorded, in its own folder, is deleted with the rest unread
                if (!Files.isRegularFile(file)) continue;
                String name = file.getFileName().toString();
                byte[] bytes = Files.readAllBytes(file);
                if (name.endsWith(TRACE)) Files.write(runFolder.resolve(name), scrubZip(bytes, login));
                else if (name.endsWith(BROWSER_LOG)) Files.write(runFolder.resolve(name), scrub(bytes, login));
            }
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        } finally {
            Workspace.deleteTree(raw);
        }
    }

    /**
     * A zip with each entry scrubbed, its name kept: a trace names its resources by their hash. A picture or a font is
     * copied as it is: it cannot hold the login as text, and a few of its bytes changed would spoil it.
     */
    static byte[] scrubZip(byte[] zip, Credentials login) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(zip.length);
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip)); ZipOutputStream scrubbed = new ZipOutputStream(out)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                scrubbed.putNextEntry(new ZipEntry(entry.getName()));
                byte[] bytes = in.readAllBytes();
                scrubbed.write(isPictureOrFont(bytes) ? bytes : scrub(bytes, login));
                scrubbed.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /** The first bytes of a JPEG, PNG, GIF, WebP, WOFF or WOFF2 file: what a trace's screenshots and pages' fonts are. */
    private static final List<byte[]> PICTURES_AND_FONTS = List.of(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
            new byte[] {(byte) 0x89, 'P', 'N', 'G'}, new byte[] {'G', 'I', 'F', '8'}, new byte[] {'R', 'I', 'F', 'F'},
            new byte[] {'w', 'O', 'F', 'F'}, new byte[] {'w', 'O', 'F', '2'});

    static boolean isPictureOrFont(byte[] bytes) {
        return PICTURES_AND_FONTS.stream().anyMatch(magic -> bytes.length >= magic.length
                && Arrays.equals(bytes, 0, magic.length, magic, 0, magic.length));
    }

    /**
     * Bytes with the login replaced by its placeholders, in each form a page, a request or a trace may hold it: as
     * typed, escaped in JSON, encoded in an address or a form, in base64 — the login alone, or as a Basic
     * authorization. The password first, should it contain the username.
     */
    static byte[] scrub(byte[] bytes, Credentials login) {
        byte[] scrubbed = bytes;
        for (Map.Entry<String, String> form : forms(login).entrySet()) {
            scrubbed = replace(scrubbed, form.getKey().getBytes(StandardCharsets.UTF_8), form.getValue().getBytes(StandardCharsets.UTF_8));
        }
        return scrubbed;
    }

    /** Each form of the login, and the placeholder it becomes. */
    private static Map<String, String> forms(Credentials login) {
        Map<String, String> forms = new LinkedHashMap<>();
        // shorter, a credential would replace ordinary words: Credentials.scrub keeps it too
        if (login.password().length() >= Credentials.SCRUBBED_FROM_LENGTH) {
            if (login.username().length() >= Credentials.SCRUBBED_FROM_LENGTH) {
                forms.put(base64(login.username() + ":" + login.password()), base64(BrowserStep.USERNAME + ":" + BrowserStep.PASSWORD));
            }
            formsOf(login.password(), BrowserStep.PASSWORD, forms);
        }
        if (login.username().length() >= Credentials.SCRUBBED_FROM_LENGTH) formsOf(login.username(), BrowserStep.USERNAME, forms);
        return forms;
    }

    private static void formsOf(String secret, String placeholder, Map<String, String> forms) {
        String encoded = URLEncoder.encode(secret, StandardCharsets.UTF_8);
        forms.putIfAbsent(json(secret), placeholder);
        forms.putIfAbsent(encoded, placeholder);
        forms.putIfAbsent(encoded.replace("+", "%20"), placeholder);
        // as a page's script encodes it in an address: encodeURIComponent leaves these as they are
        forms.putIfAbsent(encoded.replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")")
                .replace("%7E", "~"), placeholder);
        forms.putIfAbsent(base64(secret), placeholder);
        forms.putIfAbsent(secret, placeholder);
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** A text as a JSON string holds it, its quotes left out. */
    private static String json(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }

    private static byte[] replace(byte[] bytes, byte[] what, byte[] with) {
        if (what.length == 0 || indexOf(bytes, what, 0) < 0) return bytes;
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        int from = 0;
        for (int at = indexOf(bytes, what, 0); at >= 0; at = indexOf(bytes, what, from)) {
            out.write(bytes, from, at - from);
            out.writeBytes(with);
            from = at + what.length;
        }
        out.write(bytes, from, bytes.length - from);
        return out.toByteArray();
    }

    private static int indexOf(byte[] bytes, byte[] what, int from) {
        outer:
        for (int i = from; i <= bytes.length - what.length; i++) {
            for (int j = 0; j < what.length; j++) {
                if (bytes[i + j] != what[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    /** What each failed test of the run left in that folder, by class: see {@link Failure}. */
    public static Map<String, Failure> failures(Path folder, RunRecord run) {
        Map<String, Failure> failures = new LinkedHashMap<>();
        for (TestResult result : run.results()) {
            String testClass = result.testClass();
            int step = JUnitTestWriter.stepNumber(result.testMethod());
            // a test written by hand has no step: what it left is not JTests' to say
            if (result.outcome() != TestOutcome.FAILED || step == 0 || failures.containsKey(testClass)
                    || !JavaNames.CLASS_NAME.matcher(testClass).matches()) continue;
            failures.put(testClass, failure(folder, testClass, step));
        }
        return failures;
    }

    /** What a failed test left, read from the run's folder: see {@link Failure}. */
    static Failure failure(Path runFolder, String testClass, int step) {
        String screenshot = testClass + TestEnvironment.SCREENSHOT_OF_STEP + step + TestEnvironment.SCREENSHOT;
        String trace = testClass + TRACE;
        Path log = runFolder.resolve(testClass + BROWSER_LOG);
        String url = "", title = "";
        List<Told> told = new ArrayList<>();
        if (Files.isRegularFile(log)) {
            try {
                for (Told line : told(Files.readAllLines(log, StandardCharsets.UTF_8))) {
                    if (line.kind().equals(PAGE_URL)) url = line.text();
                    else if (line.kind().equals(PAGE_TITLE)) title = line.text();
                    else told.add(line);
                }
            } catch (IOException unread) {
                // a log that cannot be read: the failure goes without what the browser told
            }
        }
        Recording recording = Files.isRegularFile(log) ? Recording.KEPT : Files.isDirectory(runFolder.resolve(RAW)) ? Recording.PENDING : Recording.NONE;
        return new Failure(testClass, step, Files.isRegularFile(runFolder.resolve(screenshot)) ? screenshot : null,
                Files.isRegularFile(runFolder.resolve(trace)) ? trace : null, recording, url, title, List.copyOf(told));
    }

    /** The raw files of runs that never ended — the program quit during them —: unscrubbed, they are deleted. */
    static void deleteUnended(Path runs) {
        if (!Files.isDirectory(runs)) return;
        try (Stream<Path> folders = Files.list(runs)) {
            for (Path folder : folders.toList()) {
                if (Files.isDirectory(folder.resolve(RAW))) Workspace.deleteTree(folder.resolve(RAW));
            }
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** The lines a test wrote, each its step, its kind and its text on one line; a line of another form is left out. */
    static List<Told> told(List<String> lines) {
        List<Told> told = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.split("\t", 3);
            if (parts.length < 3 || !parts[0].matches("[0-9]{1,3}")) continue;
            String text = unescaped(parts[2]);
            told.add(new Told(Integer.parseInt(parts[0]), parts[1], text.length() > LONGEST_TOLD ? text.substring(0, LONGEST_TOLD) + "…" : text));
        }
        return told;
    }

    /** A text the test put on one line: a backslash doubled, a line break said as a backslash and n. */
    private static String unescaped(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
