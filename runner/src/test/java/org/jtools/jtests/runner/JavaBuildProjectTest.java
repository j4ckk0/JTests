package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestTransfer;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.platform.suite.api.Suite;

import com.microsoft.playwright.Playwright;

/**
 * An exported Maven project against what JTests compiles the saved tests with: the versions it names are those of the
 * jars on this classpath — the program's —, and its sources compile for the Java release its pom asks.
 */
class JavaBuildProjectTest {

    @Test
    void namesTheVersionsOfTheLibrariesJTestsCompilesTheTestsWith() {
        assertEquals(Versions.JUNIT, org.junit.jupiter.api.Test.class.getPackage().getImplementationVersion(), "JUnit Jupiter's");
        assertEquals(Versions.PLAYWRIGHT, Playwright.class.getPackage().getImplementationVersion(), "Playwright for Java's");
        // the suite engine's: the Platform's version JUnit's BOM gives with Jupiter's, the same minor and patch
        String suite = Suite.class.getPackage().getImplementationVersion();
        assertEquals(Versions.JUNIT.substring(Versions.JUNIT.indexOf('.')), suite.substring(suite.indexOf('.')), "the Platform suite's: " + suite);
    }

    @Test
    void exportsSourcesThatCompileForTheReleaseItsPomAsks(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder.resolve("workspace")), new JUnitTestExecutor(), Map::of);
        Site site = workbench.sites().save("", "Shop", "https://shop.example/home");
        workbench.library().save(site.id(), new TestPlan("OrderTea", "Order tea", URI.create("https://shop.example/home"), null, List.of(
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#username"), BrowserStep.USERNAME, "Type your username."),
                new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#password"), BrowserStep.PASSWORD, "Type your password."),
                new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.CSS, "form button"), null, "Send the login form.")), false, null, List.of(
                PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, "https://shop.example/orders?new=1", "Go to a new order")),
                PlanStep.of(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.LABEL, "Product"), "Tea", "Choose the tea")),
                new PlanStep(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "Save it"),
                        new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, "[role=status]"), "Order saved", "It is saved")))));
        workbench.library().save(site.id(), TestPlan.ofActions("SeeOrders", "See the orders", URI.create("https://shop.example/home"), List.of(),
                true, null, List.of(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "The orders are shown"))));
        workbench.library().saveSuite(site.id(), "Smoke", "The smoke tests", List.of("OrderTea", "SeeOrders"));

        TestTransfer.Export export = workbench.transfer().export(site.id(), List.of(), List.of("Smoke"), TestTransfer.Format.MAVEN);
        Path project = folder.resolve("project");
        unzip(export.bytes(), project);
        Path root = project.resolve("shop-tests");
        Matcher release = Pattern.compile("<maven.compiler.release>(\\d+)</maven.compiler.release>").matcher(Files.readString(root.resolve("pom.xml")));
        assertTrue(release.find());
        List<String> sources;
        try (Stream<Path> files = Files.list(root.resolve("src/test/java"))) {
            sources = files.map(Path::toString).sorted().toList();
        }
        assertEquals(3, sources.size(), sources.toString());

        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        List<String> arguments = new ArrayList<>(List.of("--release", release.group(1), "-encoding", "UTF-8", "-proc:none", "-Xlint:none",
                "-classpath", System.getProperty("java.class.path"), "-d", folder.resolve("classes").toString()));
        arguments.addAll(sources);
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int status = javac.run(null, errors, errors, arguments.toArray(String[]::new));
        assertEquals(0, status, "the exported sources compile for Java " + release.group(1) + ":\n" + errors.toString(StandardCharsets.UTF_8));
        assertTrue(Integer.parseInt(release.group(1)) < Runtime.version().feature(), "the tests JTests writes ask for less than its own Java");
        assertTrue(Files.exists(folder.resolve("classes").resolve("Smoke.class")));
        assertTrue(System.getProperty("java.class.path").contains(File.pathSeparator), "compiled against the program's jars");
    }

    private static void unzip(byte[] zip, Path into) throws Exception {
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                Path file = into.resolve(entry.getName()).normalize();
                assertTrue(file.startsWith(into), entry.getName());
                Files.createDirectories(file.getParent());
                Files.write(file, in.readAllBytes());
            }
        }
    }
}
