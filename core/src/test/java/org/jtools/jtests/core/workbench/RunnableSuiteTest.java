package org.jtools.jtests.core.workbench;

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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.RunnableParts.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A ready-to-run suite, made from parts that stand for a JTests' own — a runtime, Node.js, a jar and their licences,
 * laid out as a distribution lays them out — on a workspace of the test's own, its exports beside it: the archive's
 * layout and modes, its launcher, what it runs, the licences it carries, and the refusals when a part is missing.
 * The executor pretends to compile, a class file per class.
 */
class RunnableSuiteTest {

    private static final String SHOP = "https://shop.example/", USERNAME = "bob-the-buyer", PASSWORD = "pw-secret-41";
    private static final String MAIN = "org.jtools.jtests.runner.ConsoleRunner";
    /** A file of the runtime whose path is too long for ustar's fields, split or not: a pax header names it. */
    private static final String LONG_PATH = "legal/" + "m".repeat(120) + "/" + "f".repeat(110);

    /** Compiles each class as a class file holding its name. */
    static final class ClassFileExecutor implements TestExecutor {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) throws TestExecutionException {
            try {
                Files.createDirectories(classes);
                for (String name : classNames) Files.writeString(classes.resolve(name + ".class"), "compiled " + name);
            } catch (IOException failed) {
                throw new TestExecutionException(failed.getMessage());
            }
        }

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    }

    /** An entry of an archive: its type (tar's, '0' a file), its mode, its bytes. */
    record Entry(char type, int mode, byte[] bytes) {
        String text() { return new String(bytes, StandardCharsets.UTF_8); }
    }

    /**
     * Parts laid out as a distribution's, for that platform, under {@code folder}: a runtime whose legal/ links to
     * java.base's licence, a source zip it does not carry, and a file whose path is longer than ustar's fields.
     */
    static RunnableParts parts(Path folder, Platform platform) throws IOException {
        boolean windows = platform.isWindows();
        Path jre = folder.resolve("jre"), node = folder.resolve(windows ? "node/node.exe" : "node/node");
        write(jre.resolve(windows ? "bin/java.exe" : "bin/java"), "a java", true);
        write(jre.resolve("lib/modules"), "the modules", false);
        write(jre.resolve("lib/src.zip"), "the sources", false);
        write(jre.resolve("legal/java.base/LICENSE"), "GPL v2 with the Classpath exception", false);
        write(jre.resolve(LONG_PATH), "a long way down", false);
        Path linked = jre.resolve("legal/java.compiler/LICENSE");
        Files.createDirectories(linked.getParent());
        try {
            Files.createSymbolicLink(linked, Path.of("../java.base/LICENSE"));
        } catch (UnsupportedOperationException | IOException noLinks) {
            write(linked, "GPL v2 with the Classpath exception", false);
        }
        write(node, "a node", true);
        write(folder.resolve("node/LICENSE"), "MIT, and what Node.js embeds", false);
        write(folder.resolve("jtests.jar"), "a jar", false);
        write(folder.resolve("LICENSE"), "Apache License 2.0", false);
        write(folder.resolve("NOTICE"), "JTests' notice", false);
        write(folder.resolve("licences/README.md"), "which licence is where", false);
        write(folder.resolve("licences/junit-jupiter-api/META-INF/LICENSE.md"), "EPL 2.0", false);
        return new RunnableParts(platform, jre, node, folder.resolve("node/LICENSE"), folder.resolve("jtests.jar"), MAIN,
                folder.resolve("LICENSE"), folder.resolve("NOTICE"), List.of(folder.resolve("licences")));
    }

    private static void write(Path file, String text, boolean executable) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(executable ? "rwxr-xr-x" : "rw-r--r--"));
        } catch (UnsupportedOperationException notPosix) {
            // Windows: no mode, which its zip does not carry either
        }
    }

    /** The shop's site, with a test that logs in, one that does not, and a suite of both; the site's login given. */
    private static Site shop(Workbench workbench) {
        Site site = workbench.sites().save("", "The Shop", SHOP);
        workbench.library().save(site.id(), new TestPlan("OrderTea", "Order tea", URI.create(SHOP), null, List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
                new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "Send the login form.")), false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, WebAddress.originOf(URI.create(SHOP)) + "/orders", "Go to the orders")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved", "It is saved")))));
        workbench.library().save(site.id(), TestPlan.ofActions("SeeOrders", "See the orders", URI.create(SHOP), List.of(), false, null,
                List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown"))));
        workbench.library().saveSuite(site.id(), "Smoke", "The smoke tests", List.of("OrderTea", "SeeOrders"));
        workbench.sites().setLogin(site.id(), USERNAME, PASSWORD);
        return site;
    }

    @Test
    void saysInItsNoticeWhenItCarriesAWholeJdk(@TempDir Path folder) throws Exception {
        RunnableParts parts = parts(folder.resolve("jtests"), Platform.LINUX_X64);
        String linked = RunnableSuite.notice(parts);
        assertFalse(linked.contains("source build"), "a runtime linked by jlink, as a distribution's: the notice as it is");
        Files.createDirectories(parts.javaHome().resolve("include"));
        assertTrue(RunnableSuite.notice(parts).contains("its jre/ is that build's whole JDK"), "a source build's JDK, said so");
    }

    @Test
    void writesASuiteThatRunsWithWhatItCarriesBesideTheWorkspace(@TempDir Path folder) throws IOException {
        RunnableParts parts = parts(folder.resolve("jtests"), Platform.LINUX_X64);
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of, () -> parts);
        Site site = shop(workbench);

        TestTransfer.RunnableExport export = workbench.transfer().exportRunnable(site.id(), List.of(), List.of("Smoke"));
        assertEquals("the-shop-Smoke-linux.tar.gz", export.fileName(), "the site, the suite, the platform");
        assertEquals(folder.resolve("exports").resolve(export.fileName()), export.file(), "beside the workspace, not in it");
        assertEquals(Files.size(export.file()), export.size());
        assertEquals(Platform.LINUX_X64, export.platform());
        assertEquals(export.file(), workbench.transfer().exportedFile(export.fileName()));
        assertFalse(Files.exists(folder.resolve("workspace/sites/the-shop/build")) && Files.list(folder.resolve("workspace/sites/the-shop/build")).findAny().isPresent(),
                "the compiled classes are not left in the workspace");

        Map<String, Entry> archive = untar(export.file());
        String top = "the-shop-Smoke-linux/";
        assertTrue(archive.keySet().stream().allMatch(path -> path.startsWith(top)), "one folder: " + archive.keySet());
        for (String file : List.of("README.md", "LICENSE", "NOTICE", "run-tests.sh", "jtests.jar", "jre/bin/java", "jre/lib/modules", "node/node",
                "node/LICENSE", "licences/README.md", "licences/Apache-2.0.txt", "licences/junit-jupiter-api/META-INF/LICENSE.md",
                "jre/legal/java.base/LICENSE", "tests/run.properties", "tests/classes/Smoke.class", "tests/classes/OrderTea.class",
                "tests/java/Smoke.java", "tests/java/OrderTea.java", "tests/java/SeeOrders.java")) {
            assertTrue(archive.containsKey(top + file), file + " in " + archive.keySet());
        }
        assertFalse(archive.containsKey(top + "run-tests.bat"), "Linux's launcher only");
        assertFalse(archive.containsKey(top + "jre/lib/src.zip"), "the runtime's sources are not what a run uses");
        assertTrue(archive.keySet().stream().noneMatch(path -> path.contains("playwright/browsers") || path.contains("chromium")), "no browser carried");
        assertEquals("GPL v2 with the Classpath exception", archive.get(top + "jre/legal/java.compiler/LICENSE").text(), "a licence's link, followed");
        assertEquals("a long way down", archive.get(top + "jre/" + LONG_PATH).text(), "a path longer than ustar's fields");
        assertEquals("Apache License 2.0", archive.get(top + "licences/Apache-2.0.txt").text());

        assertEquals(0755, archive.get(top + "run-tests.sh").mode(), "the launcher runs once unpacked");
        assertEquals(0755, archive.get(top + "jre/bin/java").mode());
        assertEquals(0755, archive.get(top + "node/node").mode());
        assertEquals(0644, archive.get(top + "README.md").mode());
        assertEquals(0644, archive.get(top + "jre/lib/modules").mode());
        assertEquals('5', archive.get(top + "jre/").type(), "its folders, before what they hold");
        assertEquals(0755, archive.get(top + "jre/").mode());

        String launcher = archive.get(top + "run-tests.sh").text();
        assertTrue(launcher.startsWith("#!/bin/sh\n"), launcher);
        assertTrue(launcher.contains("export PLAYWRIGHT_NODEJS_PATH=\"$here/node/node\""), "Playwright's driver on the Node.js carried");
        assertTrue(launcher.contains("export PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1"));
        assertTrue(launcher.contains("if [ -z \"${" + TestEnvironment.CHANNEL + "+set}\" ]"), "a channel set is kept");
        assertTrue(launcher.indexOf(TestEnvironment.CHANNEL + "=chrome") < launcher.indexOf(TestEnvironment.CHANNEL + "=msedge"), "Chrome, else Edge");
        assertTrue(launcher.contains("[ -x /opt/google/chrome/chrome ]") && launcher.contains("[ -x /opt/microsoft/msedge/msedge ]"));
        assertTrue(launcher.contains("export " + TestEnvironment.REPORT_DIR + "=\"${" + TestEnvironment.REPORT_DIR + ":-$here/reports}\""));
        assertTrue(launcher.contains("exec \"$here/jre/bin/java\" -cp \"$here/tests/classes:$here/jtests.jar\" " + MAIN + " \"$here/tests/run.properties\""),
                launcher);
        for (String passedOn : List.of(TestEnvironment.SITE_URL, TestEnvironment.USERNAME, TestEnvironment.PASSWORD, TestEnvironment.HEADLESS,
                TestEnvironment.SLOW_MO)) {
            assertTrue(launcher.contains(passedOn), passedOn + " said to pass on");
            assertTrue(launcher.lines().filter(line -> !line.strip().startsWith("#")).noneMatch(line -> line.contains(passedOn + "=")),
                    passedOn + " never set by the launcher");
        }

        Properties run = new Properties();
        run.load(new StringReader(archive.get(top + "tests/run.properties").text()));
        assertEquals("Smoke", run.getProperty("classes"), "the suite runs its tests: each once");
        assertEquals("OrderTea,SeeOrders", run.getProperty("tests"));
        assertEquals("The smoke tests", run.getProperty("title"));
        assertEquals("The Shop", run.getProperty("site.name"));
        assertEquals(SHOP, run.getProperty("site.url"));

        String readme = archive.get(top + "README.md").text();
        for (String said : List.of("./run-tests.sh", TestEnvironment.SITE_URL, TestEnvironment.USERNAME, TestEnvironment.PASSWORD,
                TestEnvironment.HEADLESS, TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR, "| `0` | every test passed |", "| `1` |",
                "reports/report.md", "Google\nChrome or Microsoft Edge", "Linux x64", "NOTICE", "licences/", "jre/legal/", "node/LICENSE")) {
            assertTrue(readme.contains(said), said + " in the README:\n" + readme);
        }
        for (Map.Entry<String, Entry> entry : archive.entrySet()) {
            assertFalse(entry.getValue().text().contains(PASSWORD) || entry.getValue().text().contains(USERNAME), "no login in " + entry.getKey());
        }
    }

    @Test
    void namesTheArchiveAfterWhatItRuns(@TempDir Path folder) throws IOException {
        RunnableParts parts = parts(folder.resolve("jtests"), Platform.LINUX_X64);
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of, () -> parts);
        Site site = shop(workbench);
        assertEquals("the-shop-OrderTea-linux.tar.gz", workbench.transfer().exportRunnable(site.id(), List.of("OrderTea"), List.of()).fileName());
        TestTransfer.RunnableExport two = workbench.transfer().exportRunnable(site.id(), List.of("OrderTea", "SeeOrders"), List.of());
        assertEquals("the-shop-tests-linux.tar.gz", two.fileName());
        Properties run = new Properties();
        run.load(new StringReader(untar(two.file()).get("the-shop-tests-linux/tests/run.properties").text()));
        assertEquals("OrderTea,SeeOrders", run.getProperty("classes"), "the tests no suite holds, each run");
        // the same name again: the archive replaced, never a second one beside it
        workbench.transfer().exportRunnable(site.id(), List.of("OrderTea", "SeeOrders"), List.of());
        try (var files = Files.list(folder.resolve("exports"))) {
            assertEquals(List.of("the-shop-OrderTea-linux.tar.gz", "the-shop-tests-linux.tar.gz"),
                    files.map(file -> file.getFileName().toString()).sorted().toList());
        }
    }

    @Test
    void writesAZipForWindowsWithItsLauncherInCrlf(@TempDir Path folder) throws IOException {
        RunnableParts parts = parts(folder.resolve("jtests"), Platform.WINDOWS_X64);
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of, () -> parts);
        Site site = shop(workbench);
        TestTransfer.RunnableExport export = workbench.transfer().exportRunnable(site.id(), List.of(), List.of("Smoke"));
        assertEquals("the-shop-Smoke-windows.zip", export.fileName());
        Map<String, Entry> archive = unzip(export.file());
        String top = "the-shop-Smoke-windows/";
        for (String file : List.of("run-tests.bat", "jre/bin/java.exe", "node/node.exe", "node/LICENSE", "jtests.jar", "licences/README.md",
                "tests/classes/Smoke.class", "README.md")) {
            assertTrue(archive.containsKey(top + file), file + " in " + archive.keySet());
        }
        assertFalse(archive.containsKey(top + "run-tests.sh"));
        String launcher = archive.get(top + "run-tests.bat").text();
        assertTrue(launcher.startsWith("@echo off\r\n"), "cmd.exe's line ends");
        assertFalse(launcher.replace("\r\n", "").contains("\n"), "every line ends in CRLF");
        assertTrue(launcher.contains("set \"PLAYWRIGHT_NODEJS_PATH=%HERE%node\\node.exe\""), launcher);
        assertTrue(launcher.contains("set \"PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1\""));
        assertTrue(launcher.contains("if defined " + TestEnvironment.CHANNEL + " goto browser"));
        assertTrue(launcher.contains("if exist \"%ProgramFiles(x86)%\\Google\\Chrome\\Application\\chrome.exe\" goto chrome"));
        assertFalse(launcher.contains("(\r\n"), "no block, where %ProgramFiles(x86)%'s parenthesis would end it");
        assertTrue(launcher.contains("if not defined " + TestEnvironment.REPORT_DIR + " set \"" + TestEnvironment.REPORT_DIR + "=%HERE%reports\""));
        assertTrue(launcher.contains("\"%HERE%jre\\bin\\java.exe\" -cp \"%HERE%tests\\classes;%HERE%jtests.jar\" " + MAIN
                + " \"%HERE%tests\\run.properties\""), launcher);
        assertTrue(launcher.contains("exit /b %STATUS%"), "the tests' exit code, the launcher's");
        assertTrue(archive.get(top + "README.md").text().contains("Windows x64"));
    }

    @Test
    void refusesToCarryAPartWithoutItsLicenceAndWritesNothing(@TempDir Path folder) throws IOException {
        RunnableParts parts = parts(folder.resolve("jtests"), Platform.LINUX_X64);
        Files.delete(parts.nodeLicence());
        Files.delete(parts.javaHome().resolve("legal/java.base/LICENSE"));
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of, () -> parts);
        Site site = shop(workbench);
        JTestsException refused = assertThrows(JTestsException.class, () -> workbench.transfer().exportRunnable(site.id(), List.of(), List.of("Smoke")));
        assertTrue(refused.getMessage().contains("Node.js' licence (" + parts.nodeLicence() + ")"), refused.getMessage());
        assertTrue(refused.getMessage().contains("the Java runtime's licence"), refused.getMessage());
        assertFalse(Files.exists(folder.resolve("exports")) && Files.list(folder.resolve("exports")).findAny().isPresent(), "nothing written");

        RunnableParts noLibraries = new RunnableParts(Platform.LINUX_X64, parts(folder.resolve("other"), Platform.LINUX_X64).javaHome(),
                parts.node(), folder.resolve("other/node/LICENSE"), parts.programJar(), MAIN, parts.licence(), parts.notice(),
                List.of(folder.resolve("no-such-folder")));
        JTestsException noTexts = assertThrows(JTestsException.class, () -> RunnableSuite.check(noLibraries));
        assertTrue(noTexts.getMessage().contains("the licences of the libraries in JTests' jar"), noTexts.getMessage());
        assertTrue(noTexts.getMessage().contains("licences/README.md"), noTexts.getMessage());

        RunnableParts classes = new RunnableParts(Platform.LINUX_X64, noLibraries.javaHome(), parts.node(), noLibraries.nodeLicence(),
                folder.resolve("jtests"), MAIN, parts.licence(), parts.notice(), List.of(folder.resolve("other/licences")));
        assertTrue(assertThrows(JTestsException.class, () -> RunnableSuite.check(classes)).getMessage().contains("JTests' jar"), "a folder of classes is no jar");
    }

    @Test
    void refusesWhatItCannotMakeOrServe(@TempDir Path folder) throws IOException {
        Workbench without = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of);
        Site site = shop(without);
        JTestsException noParts = assertThrows(JTestsException.class, () -> without.transfer().exportRunnable(site.id(), List.of("OrderTea"), List.of()));
        assertTrue(noParts.getMessage().contains("ready-to-run"), noParts.getMessage());

        RunnableParts parts = parts(folder.resolve("jtests"), Platform.LINUX_X64);
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new ClassFileExecutor(), Map::of, () -> parts);
        assertTrue(assertThrows(JTestsException.class, () -> workbench.transfer().exportRunnable(site.id(), List.of(), List.of()))
                .getMessage().contains("Choose"));
        Site withLogin = workbench.sites().save("", "With login", "https://bob:secret@shop.example/");
        assertTrue(assertThrows(JTestsException.class, () -> workbench.transfer().exportRunnable(withLogin.id(), List.of("Any"), List.of()))
                .getMessage().contains("login"));
        for (String name : List.of("../workspace/sites.json", "the-shop-Smoke-linux.tar.gz/../../x", "sites.json", "the-shop-Smoke-macos.tar.gz", "")) {
            assertThrows(JTestsException.class, () -> workbench.transfer().exportedFile(name), name);
        }
        assertThrows(JTestsException.class, () -> workbench.transfer().exportedFile("the-shop-Smoke-linux.tar.gz"), "not written yet");
    }

    @Test
    void tellsThePlatformsItIsMadeFor() {
        assertEquals(Platform.LINUX_X64, Platform.of("Linux", "amd64").orElseThrow());
        assertEquals(Platform.WINDOWS_X64, Platform.of("Windows 11", "amd64").orElseThrow());
        assertTrue(Platform.of("Linux", "aarch64").isEmpty(), "its runtime and Node.js are x64's");
        assertTrue(Platform.of("Mac OS X", "x86_64").isEmpty());
    }

    /** A tar.gz's entries, read as tar reads them: ustar's prefix and name, a pax header's path, each header's checksum checked. */
    static Map<String, Entry> untar(Path file) throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            String paxPath = null;
            while (true) {
                byte[] header = in.readNBytes(512);
                if (header.length < 512 || allZero(header)) break;
                long sum = 0;
                for (int i = 0; i < 512; i++) sum += i >= 148 && i < 156 ? ' ' : header[i] & 0xff;
                assertEquals(sum, Long.parseLong(field(header, 148, 7).strip(), 8), "the header's checksum");
                assertEquals("ustar", field(header, 257, 6));
                int mode = Integer.parseInt(field(header, 100, 8).strip(), 8);
                int size = (int) Long.parseLong(field(header, 124, 12).strip(), 8);
                char type = (char) header[156];
                byte[] content = in.readNBytes(size);
                in.readNBytes((512 - size % 512) % 512);
                if (type == 'x') {
                    String record = new String(content, StandardCharsets.UTF_8);
                    paxPath = record.substring(record.indexOf("path=") + 5, record.length() - 1);
                    assertEquals(content.length, Integer.parseInt(record.substring(0, record.indexOf(' '))), "a pax record's length");
                    continue;
                }
                String prefix = field(header, 345, 155), name = field(header, 0, 100);
                String path = paxPath != null ? paxPath : prefix.isEmpty() ? name : prefix + "/" + name;
                paxPath = null;
                assertFalse(entries.containsKey(path), "once: " + path);
                entries.put(path, new Entry(type, mode, content));
            }
        }
        return entries;
    }

    private static Map<String, Entry> unzip(Path file) throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(Files.readAllBytes(file)), StandardCharsets.UTF_8)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), new Entry('0', 0, in.readAllBytes()));
            }
        }
        return entries;
    }

    private static String field(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) end++;
        return new String(header, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static boolean allZero(byte[] block) {
        for (byte b : block) if (b != 0) return false;
        return true;
    }

    @Test
    void copiesAFileAtTheSizeItHadWhenItsHeaderWasWritten() throws IOException {
        byte[] three = {1, 2, 3};
        assertThrows(IOException.class, () -> ArchiveOut.copy(new ByteArrayInputStream(three), new ByteArrayOutputStream(), 4),
                "a file that shrank while it was read");
        ByteArrayOutputStream exact = new ByteArrayOutputStream();
        ArchiveOut.copy(new ByteArrayInputStream(three), exact, 3);
        assertArrayEquals(three, exact.toByteArray());
    }
}
