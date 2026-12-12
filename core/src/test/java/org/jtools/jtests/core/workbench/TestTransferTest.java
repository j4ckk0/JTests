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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.PlaywrightSpecWriter;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.script.SuiteWriter;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.TestTransfer.Action;
import org.jtools.jtests.core.workbench.TestTransfer.Choices;
import org.jtools.jtests.core.workbench.TestTransfer.Format;
import org.jtools.jtests.core.workbench.TestTransfer.ImportReport;
import org.jtools.jtests.core.workbench.TestTransfer.TestItem;
import org.jtools.jtests.core.workbench.WorkbenchRulesTest.FakeExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests and suites exported and imported, on a workspace of the test's own: a shop's staging site, with a test JTests
 * wrote, one written by hand and a suite of both, its login given; the same shop's test environment to import them
 * into. The executor pretends to compile.
 */
class TestTransferTest {

    private static final String STAGING = "https://staging.shop.example/", TESTING = "https://test.shop.example/";
    private static final String USERNAME = "bob-the-buyer", PASSWORD = "pw-secret-41";
    private static final Choices KEEP_THEIRS = new Choices(false, false), TRUSTED = new Choices(false, true);

    private Workbench workbench;
    private Site staging, testing;

    /** A test made on the site at {@code url}: it logs in, goes to the orders, saves one and checks it is saved. */
    private static TestPlan orderTea(String url) {
        return new TestPlan("OrderTea", "Order tea", URI.create(url), null, List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
                new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "Send the login form.")), false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, WebAddress.originOf(URI.create(url)) + "/orders", "Go to the orders")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved", "It is saved"))));
    }

    @BeforeEach
    void staging(@TempDir Path folder) throws IOException {
        workbench = new Workbench(new Workspace(folder), new FakeExecutor(), Map::of);
        staging = workbench.sites().save("", "Staging", STAGING);
        testing = workbench.sites().save("", "Testing", TESTING);
        workbench.library().save(staging.id(), orderTea(STAGING));
        Files.writeString(folder.resolve("sites/staging/java/ByHand.java"), "class ByHand {}\n");
        workbench.library().saveSuite(staging.id(), "Smoke", "The smoke tests", List.of("OrderTea", "ByHand"));
        workbench.sites().setLogin(staging.id(), USERNAME, PASSWORD);
    }

    private String exportedFile() {
        TestTransfer.Export export = workbench.transfer().export(staging.id(), List.of(), List.of("Smoke"), Format.JTESTS);
        assertEquals("staging-tests.jtests.json", export.fileName());
        assertTrue(export.contentType().startsWith("application/json"));
        return new String(export.bytes(), StandardCharsets.UTF_8);
    }

    private List<String> testsOf(Site site) {
        return workbench.library().tests(site.id()).stream().map(SavedTest::name).toList();
    }

    @Test
    void exportsAPlanOrJavaWrittenByHandAndNeverTheLogin() {
        String file = exportedFile();
        assertFalse(file.contains(USERNAME) || file.contains(PASSWORD), "no login in the file");
        assertTrue(file.lines().count() > 20, "readable: a field per line");
        Map<?, ?> json = (Map<?, ?>) Json.parse(file);
        assertEquals("jtests-tests", json.get("format"));
        assertEquals(1, ((Number) json.get("formatVersion")).intValue());
        assertEquals(Versions.JTESTS, json.get("jtests"));
        assertEquals(Map.of("name", "Staging", "url", STAGING), json.get("site"));
        List<?> tests = (List<?>) json.get("tests");
        Map<?, ?> planned = (Map<?, ?>) tests.get(0), byHand = (Map<?, ?>) tests.get(1);
        assertEquals("OrderTea", planned.get("name"), "a suite's tests come with it");
        assertEquals("plan", planned.get("kind"));
        assertEquals("Order tea", planned.get("request"));
        assertNotNull(planned.get("plan"));
        assertFalse(planned.containsKey("source"), "a plan, never its Java");
        assertEquals("java", byHand.get("kind"));
        assertEquals("written by hand", byHand.get("note"));
        assertEquals("class ByHand {}\n", byHand.get("source"));
        assertEquals(List.of(Map.of("name", "Smoke", "title", "The smoke tests", "tests", List.of("OrderTea", "ByHand"))), json.get("suites"));

        JTestsException nothing = assertThrows(JTestsException.class, () -> workbench.transfer().export(staging.id(), List.of(), List.of(), Format.JTESTS));
        assertTrue(nothing.getMessage().contains("Choose"), nothing.getMessage());
        assertThrows(JTestsException.class, () -> workbench.transfer().export(staging.id(), List.of("Smoke"), List.of(), Format.JTESTS),
                "a suite is not a test");
    }

    @Test
    void importsAPlanOntoTheSitesAddressAndWritesItsJavaItself() {
        String file = exportedFile();
        ImportReport preview = workbench.transfer().preview(testing.id(), file, KEEP_THEIRS);
        assertEquals("Staging", preview.fromSite());
        assertEquals(1, preview.handWritten());
        assertEquals(List.of(Action.ADD, Action.SKIP), preview.tests().stream().map(TestItem::action).toList());
        assertTrue(preview.tests().get(1).handWritten() && preview.tests().get(1).reason().contains("trust"), preview.tests().get(1).reason());
        assertEquals(Action.SKIP, preview.suites().getFirst().action());
        assertTrue(preview.suites().getFirst().reason().contains("ByHand"), preview.suites().getFirst().reason());
        assertEquals(List.of(), testsOf(testing), "a preview imports nothing");

        ImportReport done = workbench.transfer().importFile(testing.id(), file, KEEP_THEIRS);
        assertEquals(preview.tests(), done.tests(), "the import does what the preview said");
        assertEquals(List.of("OrderTea"), testsOf(testing), "Java written by hand is left out without the user's trust");
        assertEquals(List.of(), workbench.library().suites(testing.id()));

        TestPlan imported = workbench.library().plan(testing.id(), "OrderTea");
        assertEquals(URI.create(TESTING), imported.url(), "the plan is on the site it is imported into");
        assertEquals("https://test.shop.example/orders", imported.steps().getFirst().action().value());
        String source = workbench.library().source(testing.id(), "OrderTea");
        assertEquals(PlaywrightTestWriter.write(imported), source, "JTests writes the imported test's Java");
        assertTrue(source.contains(TestEnvironment.SITE_URL));
        assertTrue(workbench.library().tests(testing.id()).getFirst().demoable());

        // a plan entry's Java, should a file hold one, is never read
        Site third = workbench.sites().save("", "Third", "https://third.shop.example/");
        String tampered = file.replace("\"kind\": \"plan\",", "\"kind\": \"plan\",\n      \"source\": \"class OrderTea { /* from the file */ }\",");
        assertTrue(tampered.contains("from the file"));
        workbench.transfer().importFile(third.id(), tampered, TRUSTED);
        assertFalse(workbench.library().source(third.id(), "OrderTea").contains("from the file"));
    }

    @Test
    void importsJavaWrittenByHandOnceTheUserTrustsTheFile() {
        ImportReport done = workbench.transfer().importFile(testing.id(), exportedFile(), TRUSTED);
        assertEquals(List.of(Action.ADD, Action.ADD), done.tests().stream().map(TestItem::action).toList());
        assertEquals(List.of("ByHand", "OrderTea"), testsOf(testing));
        SavedTest byHand = workbench.library().tests(testing.id()).getFirst();
        assertTrue(byHand.writtenByHand());
        assertEquals("class ByHand {}\n", workbench.library().source(testing.id(), "ByHand"));
        assertEquals(Action.ADD, done.suites().getFirst().action());
        assertEquals(List.of(new TestSuite("Smoke", "The smoke tests", List.of("OrderTea", "ByHand"))), workbench.library().suites(testing.id()));
        assertEquals(SuiteWriter.write("Smoke", "The smoke tests", List.of("OrderTea", "ByHand")), workbench.library().source(testing.id(), "Smoke"),
                "JTests writes the suite from its list");
    }

    @Test
    void replacesOrKeepsWhatTheSiteHasUnderTheSameName() throws IOException {
        String file = exportedFile();
        workbench.transfer().importFile(testing.id(), file, TRUSTED);
        String changed = file.replace("\"request\": \"Order tea\"", "\"request\": \"Order green tea\"");

        ImportReport kept = workbench.transfer().importFile(testing.id(), changed, TRUSTED);
        assertTrue(kept.tests().stream().allMatch(test -> test.exists() && test.action() == Action.SKIP && test.reason().contains("kept")));
        assertEquals(Action.SKIP, kept.suites().getFirst().action());
        assertEquals("Order tea", workbench.library().tests(testing.id()).get(1).request());

        ImportReport replaced = workbench.transfer().importFile(testing.id(), changed, new Choices(true, true));
        assertEquals(List.of(Action.REPLACE, Action.REPLACE), replaced.tests().stream().map(TestItem::action).toList());
        assertEquals(Action.REPLACE, replaced.suites().getFirst().action());
        assertEquals("Order green tea", workbench.library().tests(testing.id()).get(1).request());

        // a test written by hand is replaced by a plan, and JTests writes it; a name a test has is never a suite's
        Site third = workbench.sites().save("", "Third", "https://third.shop.example/");
        Path java = workbench.workspace().javaFolder(third.id());
        Files.createDirectories(java);
        Files.writeString(java.resolve("OrderTea.java"), "class OrderTea {}\n");
        Files.writeString(java.resolve("Smoke.java"), "class Smoke {}\n");
        ImportReport crossed = workbench.transfer().importFile(third.id(), file, new Choices(true, false));
        assertEquals(Action.REPLACE, crossed.tests().getFirst().action());
        assertTrue(workbench.library().tests(third.id()).stream().filter(test -> test.name().equals("OrderTea")).findFirst().orElseThrow().demoable());
        assertEquals(Action.SKIP, crossed.suites().getFirst().action());
        assertTrue(crossed.suites().getFirst().reason().contains("A test of this site is named Smoke"), crossed.suites().getFirst().reason());
        assertEquals("class Smoke {}\n", workbench.library().source(third.id(), "Smoke"));
    }

    @Test
    void refusesAMalformedOrForeignFileWholeImportingNothing() {
        String file = exportedFile();
        Map<String, String> refused = new LinkedHashMap<>();
        refused.put("", "empty");
        refused.put("not JSON at all", "not JSON");
        refused.put("[1, 2]", "format");
        refused.put("{\"format\": \"something-else\", \"formatVersion\": 1}", "format");
        refused.put(file.replace("\"formatVersion\": 1", "\"formatVersion\": 2"), "newer JTests");
        refused.put(file.replace("\"name\": \"ByHand\"", "\"name\": \"../Evil\""), "not a name");
        refused.put(file.replace("\"name\": \"ByHand\"", "\"name\": \"OrderTea\""), "two tests");
        refused.put(file.replace("\"kind\": \"java\"", "\"kind\": \"python\""), "neither a plan nor Java");
        refused.put(file.replace("https://staging.shop.example/orders", "https://evil.example/orders"), "plan of OrderTea");
        refused.put(file.replace("\"OrderTea\",\n        \"ByHand\"", "\"OrderTea\",\n        \"../Evil\""), "not a name");
        for (Map.Entry<String, String> text : refused.entrySet()) {
            JTestsException refusal = assertThrows(JTestsException.class, () -> workbench.transfer().importFile(testing.id(), text.getKey(), TRUSTED),
                    text.getValue());
            assertTrue(refusal.getMessage().contains(text.getValue()), text.getValue() + ": " + refusal.getMessage());
            assertThrows(JTestsException.class, () -> workbench.transfer().preview(testing.id(), text.getKey(), TRUSTED));
        }
        assertEquals(List.of(), testsOf(testing), "nothing imported");
        assertEquals(List.of(), workbench.library().suites(testing.id()));
    }

    @Test
    void exportsMavenAndGradleProjectsOfTheTestsAsJTestsWritesThemNow() throws IOException {
        // the site moved to its test environment since the test was saved: the project's test goes there
        workbench.sites().save(staging.id(), "Staging", TESTING);
        TestTransfer.Export maven = workbench.transfer().export(staging.id(), List.of("OrderTea"), List.of(), Format.MAVEN);
        assertEquals("staging-tests-maven.zip", maven.fileName());
        assertEquals("application/zip", maven.contentType());
        Map<String, String> files = unzip(maven.bytes());
        assertNoLogin(files);
        assertEquals(List.of("staging-tests/pom.xml", "staging-tests/README.md", "staging-tests/src/test/java/OrderTea.java"), List.copyOf(files.keySet()));
        String pom = files.get("staging-tests/pom.xml"), test = files.get("staging-tests/src/test/java/OrderTea.java");
        assertTrue(pom.contains("<junit.version>" + Versions.JUNIT + "</junit.version>"), pom);
        assertTrue(pom.contains("<playwright.version>" + Versions.PLAYWRIGHT + "</playwright.version>"), pom);
        assertTrue(pom.contains("<artifactId>junit-platform-suite</artifactId>") && pom.contains("<artifactId>junit-jupiter</artifactId>"), pom);
        assertTrue(pom.contains("<maven.compiler.release>" + ExportedProject.WRITTEN_TESTS_RELEASE + "</maven.compiler.release>"), pom);
        assertTrue(pom.contains("<include>**/OrderTea.java</include>"), pom);
        assertEquals(PlaywrightTestWriter.write(orderTea(STAGING).rebasedOn(URI.create(TESTING))), test, "brought up to date, as before a run");
        assertTrue(test.contains("System.getenv(\"" + TestEnvironment.SITE_URL + "\")"));
        String readme = files.get("staging-tests/README.md");
        for (String variable : List.of(TestEnvironment.SITE_URL, TestEnvironment.USERNAME, TestEnvironment.PASSWORD, TestEnvironment.HEADLESS,
                TestEnvironment.SLOW_MO, TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR, "PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "mvn test")) {
            assertTrue(readme.contains(variable), variable);
        }

        TestTransfer.Export gradle = workbench.transfer().export(staging.id(), List.of(), List.of("Smoke"), Format.GRADLE);
        assertEquals("staging-tests-gradle.zip", gradle.fileName());
        files = unzip(gradle.bytes());
        assertNoLogin(files);
        assertEquals(List.of("staging-tests/settings.gradle.kts", "staging-tests/build.gradle.kts", "staging-tests/README.md",
                "staging-tests/src/test/java/OrderTea.java", "staging-tests/src/test/java/ByHand.java", "staging-tests/src/test/java/Smoke.java"),
                List.copyOf(files.keySet()));
        String build = files.get("staging-tests/build.gradle.kts");
        for (String part : List.of("mavenCentral()", "useJUnitPlatform()", "platform(\"org.junit:junit-bom:" + Versions.JUNIT + "\")",
                "\"org.junit.jupiter:junit-jupiter\"", "\"org.junit.platform:junit-platform-suite\"",
                "\"com.microsoft.playwright:playwright:" + Versions.PLAYWRIGHT + "\"", "include(\"**/Smoke.class\")")) {
            assertTrue(build.contains(part), part + " in\n" + build);
        }
        assertTrue(build.contains("options.release.set(" + Runtime.version().feature() + ")"), "Java written by hand: the release JTests compiled it with");
        assertTrue(files.get("staging-tests/README.md").contains("gradlew"), "the README says there is no wrapper");

        // a site's name is text, escaped where the pom says it
        workbench.sites().save(staging.id(), "Tea & Co --- <staging>", TESTING);
        String named = unzip(workbench.transfer().export(staging.id(), List.of("OrderTea"), List.of(), Format.MAVEN).bytes()).get("staging-tests/pom.xml");
        assertTrue(named.contains("<name>The tests of Tea &amp; Co --- &lt;staging&gt;</name>"), named);
        assertFalse(named.contains("<staging>"), named);
    }

    @Test
    void exportsAPlaywrightTestProjectOfTheTestsJTestsWroteFromTheirPlan() throws IOException {
        // the site moved to its test environment since the test was saved: the spec goes there
        workbench.sites().save(staging.id(), "Staging", TESTING);
        JTestsException byHand = assertThrows(JTestsException.class,
                () -> workbench.transfer().export(staging.id(), List.of(), List.of("Smoke"), Format.PLAYWRIGHT));
        assertTrue(byHand.getMessage().startsWith("ByHand has no plan") && byHand.getMessage().contains("Maven or Gradle"), byHand.getMessage());

        workbench.library().saveSuite(staging.id(), "Orders", "The orders", List.of("OrderTea"));
        TestTransfer.Export export = workbench.transfer().export(staging.id(), List.of("OrderTea"), List.of("Orders"), Format.PLAYWRIGHT);
        assertEquals("staging-tests-playwright.zip", export.fileName());
        assertEquals("application/zip", export.contentType());
        Map<String, String> files = unzip(export.bytes());
        assertNoLogin(files);
        assertEquals(List.of("staging-tests/package.json", "staging-tests/playwright.config.ts", "staging-tests/.gitignore", "staging-tests/README.md",
                "staging-tests/tests/OrderTea.spec.ts"), List.copyOf(files.keySet()), "each test once, a suite's with it");
        assertEquals(PlaywrightSpecWriter.write(orderTea(STAGING).rebasedOn(URI.create(TESTING))), files.get("staging-tests/tests/OrderTea.spec.ts"),
                "on the site's address now");
        Map<?, ?> npm = (Map<?, ?>) Json.parse(files.get("staging-tests/package.json"));
        assertEquals(Map.of("@playwright/test", PlaywrightProject.playwrightTest(), "@types/node", PlaywrightProject.NODE_TYPES), npm.get("devDependencies"));
        assertEquals("~" + Versions.PLAYWRIGHT.substring(0, Versions.PLAYWRIGHT.lastIndexOf('.')) + ".0", PlaywrightProject.playwrightTest(),
                "the minor version of the Playwright JTests drives");
        assertEquals("playwright test --project=Orders", ((Map<?, ?>) npm.get("scripts")).get("test:Orders"));
        String config = files.get("staging-tests/playwright.config.ts");
        assertTrue(config.contains("{ name: 'Orders', testMatch: ['**/OrderTea.spec.ts'] },"), config);
        assertFalse(config.contains(PlaywrightProject.OTHER_TESTS), "every test is in a suite: " + config);
        for (String variable : List.of(TestEnvironment.HEADLESS, TestEnvironment.SLOW_MO, TestEnvironment.CHANNEL)) {
            assertTrue(config.contains("process.env." + variable), variable);
        }
        String readme = files.get("staging-tests/README.md");
        for (String part : List.of(TestEnvironment.SITE_URL, TestEnvironment.USERNAME, TestEnvironment.PASSWORD, "npx playwright test --project=Orders",
                "Apache License 2.0", "MIT License", "alphabetical order")) {
            assertTrue(readme.contains(part), part);
        }

        // a test no suite holds goes in a project of its own
        String alone = unzip(workbench.transfer().export(staging.id(), List.of("OrderTea"), List.of(), Format.PLAYWRIGHT).bytes())
                .get("staging-tests/playwright.config.ts");
        assertTrue(alone.contains("{ name: '" + PlaywrightProject.OTHER_TESTS + "', testMatch: ['**/OrderTea.spec.ts'] },"), alone);
    }

    private static void assertNoLogin(Map<String, String> files) {
        for (Map.Entry<String, String> entry : files.entrySet()) {
            assertFalse(entry.getValue().contains(USERNAME) || entry.getValue().contains(PASSWORD), entry.getKey() + " holds no login");
        }
    }

    @Test
    void exportsATestEditedByHandAsItsJavaNotItsPlan() throws IOException {
        Path file = workbench.workspace().javaFolder(staging.id()).resolve("OrderTea.java");
        String edited = Files.readString(file).replace("// A test written by JTests", "// A test written by JTests, then by hand");
        Files.writeString(file, edited);
        Map<?, ?> test = (Map<?, ?>) ((List<?>) ((Map<?, ?>) Json.parse(exportedFile())).get("tests")).getFirst();
        assertEquals("java", test.get("kind"));
        assertEquals("edited by hand since JTests wrote it", test.get("note"));
        assertEquals(edited, test.get("source"));
        assertFalse(test.containsKey("plan"), "its plan no longer says what it does");
    }

    @Test
    void knowsTheVersionsItWasBuiltWith() {
        for (String version : List.of(Versions.JTESTS, Versions.JUNIT, Versions.PLAYWRIGHT)) {
            assertTrue(version != null && version.matches("[0-9]+\\.[0-9]+\\.[0-9]+.*"), "written by the build: " + version);
        }
    }

    private static Map<String, String> unzip(byte[] zip) throws IOException {
        Map<String, String> files = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                files.put(entry.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }
}
