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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.workbench.TestTransfer.Format;

/**
 * A site's tests as a project of their own, for Maven or Gradle — to open in an IDE, or run in a build server —: the
 * tests' and suites' Java in {@code src/test/java} (the default package, as in the workspace), a build naming JUnit
 * and Playwright for Java at the versions JTests compiles the tests with ({@link Versions}), and a README saying how to
 * run them and the environment they read. It holds no login, and no library: Maven or Gradle downloads them.
 */
final class ExportedProject {

    /** The Java release the tests JTests writes need: they call String.isBlank and strip, and Path.of. */
    static final int WRITTEN_TESTS_RELEASE = 11;
    /** The plugins JTests' own build uses, with this JUnit. */
    static final String COMPILER_PLUGIN = "3.13.0", SUREFIRE_PLUGIN = "3.2.5";
    static final String SOURCES = "src/test/java/";

    /**
     * What a project holds: the site, its tests and suites, each class's Java by its name, and whether JTests wrote
     * every class as it writes them now — else some were written or edited by hand, or by an older JTests.
     */
    record Contents(Site site, List<SavedTest> tests, List<TestSuite> suites, Map<String, String> sources, boolean writtenByJTests) {

        /**
         * The Java release the project compiles for: what the tests JTests writes need; with classes it did not write
         * so, the release JTests compiled them with, which they may need.
         */
        int release() { return writtenByJTests ? WRITTEN_TESTS_RELEASE : Runtime.version().feature(); }

        /** The classes a build runs: the suites, then the tests no suite holds — each test once. */
        List<String> classesRun() {
            List<String> run = new ArrayList<>(suites.stream().map(TestSuite::name).toList());
            tests.stream().map(SavedTest::name).filter(test -> suites.stream().noneMatch(suite -> suite.tests().contains(test))).forEach(run::add);
            return run;
        }
    }

    private ExportedProject() {}

    /** The project's files, by their path in it: the build's, the README, the sources. */
    static Map<String, String> files(Contents contents, Format build, String exportedOn) {
        Map<String, String> files = new LinkedHashMap<>();
        if (build == Format.MAVEN) {
            files.put("pom.xml", pom(contents));
        } else {
            files.put("settings.gradle.kts", "rootProject.name = \"" + artifact(contents) + "\"\n");
            files.put("build.gradle.kts", gradleBuild(contents));
        }
        files.put("README.md", readme(contents, build, exportedOn));
        contents.sources().forEach((name, source) -> files.put(SOURCES + name + ".java", source));
        return files;
    }

    /** The files in a zip, under one folder: what unzipping gives. */
    static byte[] zip(String folder, Map<String, String> files) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(folder + "/" + file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return bytes.toByteArray();
    }

    /** The project's name, and its folder's: the site's id, which is a folder name already. */
    static String artifact(Contents contents) { return artifact(contents.site()); }

    /** The name of a project of the site's tests, and of its folder: the site's id, which is a folder name already. */
    static String artifact(Site site) { return site.id() + "-tests"; }

    private static String pom(Contents contents) {
        String includes = contents.classesRun().stream().map(name -> "            <include>**/" + name + ".java</include>\n").collect(Collectors.joining());
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- A site's tests, exported from JTests %s: JUnit 5 and Playwright for Java (README.md). -->
                <project xmlns="http://maven.apache.org/POM/4.0.0"
                         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                  <modelVersion>4.0.0</modelVersion>

                  <groupId>org.example</groupId>
                  <artifactId>%s</artifactId>
                  <version>1.0-SNAPSHOT</version>
                  <name>The tests of %s</name>

                  <properties>
                    <maven.compiler.release>%d</maven.compiler.release>
                    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
                    <!-- the versions JTests compiled the tests with -->
                    <junit.version>%s</junit.version>
                    <playwright.version>%s</playwright.version>
                  </properties>

                  <dependencyManagement>
                    <dependencies>
                      <!-- JUnit's versions, Jupiter's and the Platform's, as one -->
                      <dependency>
                        <groupId>org.junit</groupId>
                        <artifactId>junit-bom</artifactId>
                        <version>${junit.version}</version>
                        <type>pom</type>
                        <scope>import</scope>
                      </dependency>
                    </dependencies>
                  </dependencyManagement>

                  <dependencies>
                    <dependency>
                      <groupId>org.junit.jupiter</groupId>
                      <artifactId>junit-jupiter</artifactId>
                      <scope>test</scope>
                    </dependency>
                    <!-- the suites' engine -->
                    <dependency>
                      <groupId>org.junit.platform</groupId>
                      <artifactId>junit-platform-suite</artifactId>
                      <scope>test</scope>
                    </dependency>
                    <dependency>
                      <groupId>com.microsoft.playwright</groupId>
                      <artifactId>playwright</artifactId>
                      <version>${playwright.version}</version>
                      <scope>test</scope>
                    </dependency>
                  </dependencies>

                  <build>
                    <plugins>
                      <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-compiler-plugin</artifactId>
                        <version>%s</version>
                      </plugin>
                      <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-surefire-plugin</artifactId>
                        <version>%s</version>
                        <configuration>
                          <!-- what mvn test runs: the suites, then the tests no suite holds, so that each test runs once
                               (mvn test -Dtest=Name runs one); a class you add goes here -->
                          <includes>
                %s          </includes>
                        </configuration>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """.formatted(Versions.JTESTS, artifact(contents), xml(oneLine(contents.site().name())),
                contents.release(), Versions.JUNIT, Versions.PLAYWRIGHT, COMPILER_PLUGIN, SUREFIRE_PLUGIN, includes);
    }

    private static String gradleBuild(Contents contents) {
        String includes = contents.classesRun().stream().map(name -> "\"**/" + name + ".class\"").collect(Collectors.joining(", "));
        return """
                // The tests of %s, exported from JTests %s: JUnit 5 and Playwright for Java (README.md).
                plugins {
                    java
                }

                repositories {
                    mavenCentral()
                }

                dependencies {
                    // the versions JTests compiled the tests with: JUnit's BOM gives Jupiter's and the Platform's
                    testImplementation(platform("org.junit:junit-bom:%s"))
                    testImplementation("org.junit.jupiter:junit-jupiter")
                    testImplementation("org.junit.platform:junit-platform-suite")
                    testImplementation("com.microsoft.playwright:playwright:%s")
                    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
                }

                tasks.withType<JavaCompile>().configureEach {
                    options.encoding = "UTF-8"
                    options.release.set(%d)
                }

                tasks.test {
                    useJUnitPlatform()
                    // what gradle test runs: the suites, then the tests no suite holds, so that each test runs once; a class you add goes here
                    include(%s)
                    testLogging {
                        events("passed", "skipped", "failed")
                    }
                }
                """.formatted(oneLine(contents.site().name()), Versions.JTESTS, Versions.JUNIT, Versions.PLAYWRIGHT, contents.release(), includes);
    }

    private static String readme(Contents contents, Format build, String exportedOn) {
        boolean maven = build == Format.MAVEN;
        String name = oneLine(contents.site().name());
        StringBuilder classes = new StringBuilder("| Class | What |\n|---|---|\n");
        for (TestSuite suite : contents.suites()) {
            classes.append("| `").append(suite.name()).append("` | a suite: ").append(cell(suite.title())).append(" — ")
                    .append(String.join(", ", suite.tests())).append(" |\n");
        }
        for (SavedTest test : contents.tests()) {
            classes.append("| `").append(test.name()).append("` | ").append(test.writtenByHand() ? "written by hand" : cell(test.request()))
                    .append(test.editedByHand() ? " (edited by hand)" : "").append(" |\n");
        }
        String example = contents.classesRun().isEmpty() ? "OrderTea" : contents.classesRun().getLast();
        String run = maven ? """
                ```
                mvn test                    # the suites, then the tests no suite holds: each test once
                mvn test -Dtest=%s
                ```

                `pom.xml` lists, in surefire's `<includes>`, the classes `mvn test` runs: a class you add goes there.
                """.formatted(example) : """
                ```
                gradle test                         # the suites, then the tests no suite holds: each test once
                gradle test --tests %s
                ```

                `build.gradle.kts` lists, in the test task's `include`, the classes `gradle test` runs: a class you add goes
                there. The project has no Gradle wrapper (`gradlew`): it is a program, which JTests does not carry. IntelliJ IDEA
                and Eclipse bring their own Gradle; on the command line, use a Gradle you installed (https://gradle.org/install/:
                on Java 25, Gradle 9.1 or later), or let it write the wrapper, `gradle wrapper`.
                """.formatted(example);
        String java = contents.writtenByJTests()
                ? "The tests JTests writes need Java " + WRITTEN_TESTS_RELEASE + " or later: the project compiles for Java " + contents.release() + "."
                : "Some of these classes were written or edited by hand (or by an older JTests), and JTests compiled them with Java "
                        + contents.release() + ": the project compiles for Java " + contents.release() + ", which they may need.";
        return """
                # The tests of %s

                Exported from JTests %s on %s: tests and suites of %s (%s), as JUnit 5 classes for Playwright for Java,
                with a %s build. They are yours, under the terms you choose.

                %s
                ## Open them

                - **IntelliJ IDEA**: *File ▸ Open*, and choose this folder.
                - **Eclipse**: *File ▸ Import ▸ %s*, and choose this folder.

                Then run a suite, or a test, as any JUnit test — the green arrow beside its class in IntelliJ IDEA, *Run As ▸ JUnit
                Test* in Eclipse —, its environment (below) set in its run configuration.

                ## Run them

                %s
                ## Their environment

                | Variable | What |
                |---|---|
                | `%s=https://test.example.com/` | the site's address: each test opens it, and goes to each of the site's pages at its path there. Unset: the address the test was made with, %s |
                | `%s`, `%s` | the site's login, for a test that logs in: this project holds none |
                | `%s=false` | shows the browser (a test runs without a window by default); a test that logs in by hand needs it — Playwright's Inspector waits while you log in |
                | `%s=%s` | milliseconds between actions, to watch it |
                | `%s=chrome` (or `msedge`) | this computer's Chrome or Edge, rather than the Chromium Playwright downloads |
                | `%s=<folder>` | where a step that fails leaves a screenshot of the page |

                ## Browsers

                On its first run, Playwright for Java downloads the browsers it drives into its cache (`~/.cache/ms-playwright` on
                Linux, `%%USERPROFILE%%\\AppData\\Local\\ms-playwright` on Windows, `~/Library/Caches/ms-playwright` on macOS). With
                `%s=chrome` or `msedge`, the tests drive this computer's Chrome or Edge instead: set
                `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1` too, and Playwright downloads none.

                ## Java

                %s

                ## Third parties

                This project carries no library: %s downloads them from Maven Central as it builds.

                - JUnit 5 (`org.junit:junit-bom` %s: JUnit Jupiter, and the JUnit Platform's suite engine), under the Eclipse
                  Public License 2.0 — https://junit.org/junit5/
                - Playwright for Java (`com.microsoft.playwright:playwright` %s, with its driver and a Node.js), under the Apache
                  License 2.0 — https://github.com/microsoft/playwright-java

                The browsers Playwright downloads are under their owners' terms. JUnit, Playwright, IntelliJ IDEA, Eclipse, Maven,
                Gradle, Chrome and Edge are trademarks of their respective owners; neither this project nor JTests is affiliated
                with or endorsed by them.
                """.formatted(name, Versions.JTESTS, exportedOn, name, contents.site().url(), maven ? "Maven" : "Gradle", classes,
                maven ? "Maven ▸ Existing Maven Projects" : "Gradle ▸ Existing Gradle Project", run,
                TestEnvironment.SITE_URL, contents.site().url(), TestEnvironment.USERNAME, TestEnvironment.PASSWORD, TestEnvironment.HEADLESS,
                TestEnvironment.SLOW_MO, TestEnvironment.WATCHED_SLOW_MO, TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR,
                TestEnvironment.CHANNEL, java, maven ? "Maven" : "Gradle", Versions.JUNIT, Versions.PLAYWRIGHT);
    }

    /** A text in a Markdown table's cell: on one line, its bars escaped. */
    private static String cell(String text) { return oneLine(text).replace("|", "\\|"); }

    private static String oneLine(String text) { return text == null ? "" : text.replaceAll("[\\r\\n\\u2028\\u2029\\u0085]+", " ").strip(); }

    private static String xml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
