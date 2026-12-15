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

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.workbench.RunnableParts.Platform;

/**
 * A ready-to-run suite: a site's tests, compiled, with what runs them where neither Java, Maven nor an IDE is
 * installed — the Java runtime and the Node.js this JTests runs on, its jar, and their licences — and a launcher,
 * {@code run-tests.sh} or {@code run-tests.bat}, that runs them in this computer's Chrome or Edge, prints each step's
 * result, and exits 0 when every test passed, 1 otherwise. It is made for the platform JTests runs on, whose runtime
 * and Node.js it carries. The layout, under one folder named as the archive:
 *
 * <pre>
 * README.md, LICENSE, NOTICE       what it is and how to run it; JTests' licence and notice
 * run-tests.sh | run-tests.bat     the launcher
 * jtests.jar                       Playwright for Java, JUnit, and the main class that runs the tests
 * jre/                             the Java runtime, its licences in jre/legal/
 * node/                            Node.js, for Playwright's driver, and its LICENSE
 * licences/                        the licence texts of the libraries in jtests.jar
 * tests/run.properties             what runs: the classes, the title, the site
 * tests/classes/, tests/java/      the tests and suites, compiled, and their Java
 * </pre>
 */
final class RunnableSuite {

    static final String JAR = "jtests.jar", PROPERTIES = "tests/run.properties", CLASSES = "tests/classes", SOURCES = "tests/java";
    static final String SHELL_LAUNCHER = "run-tests.sh", BATCH_LAUNCHER = "run-tests.bat";
    /** What JTests' NOTICE adds when the runtime carried is a whole JDK, as a source build runs on, not one linked by jlink. */
    static final String WHOLE_JDK = """

            This archive was made from a source build of JTests: its jre/ is that build's whole JDK, Eclipse Temurin
            (Adoptium), rather than a runtime linked by jlink as above. It is under the same licence, the GNU General
            Public License version 2 with the Classpath Exception; its licence texts are in jre/legal/.
            """;

    /**
     * JTests' NOTICE, as the archive carries it: said of a source build's whole JDK too, which its own text, written
     * for a distribution's runtime linked by jlink, does not describe. A JDK carries C headers; a linked runtime not.
     */
    static String notice(RunnableParts parts) throws IOException {
        String notice = Files.readString(parts.notice());
        return Files.isDirectory(parts.javaHome().resolve("include")) ? notice.stripTrailing() + "\n" + WHOLE_JDK : notice;
    }

    /** What a run does not use of a JDK, and would only weigh: its sources, and the modules to link others with. */
    private static final Set<String> RUNTIME_LEFT_OUT = Set.of("lib/src.zip", "jmods");

    /** The tests run (the suites, then the tests no suite holds) and every test class among them, a suite's included. */
    record Contents(ExportedProject.Contents project, List<String> classesRun, List<String> testClasses) {

        static Contents of(ExportedProject.Contents project) {
            Set<String> testClasses = new LinkedHashSet<>();
            project.suites().forEach(suite -> testClasses.addAll(suite.tests()));
            project.tests().forEach(test -> testClasses.add(test.name()));
            return new Contents(project, project.classesRun(), List.copyOf(testClasses));
        }

        Site site() { return project.site(); }
    }

    private RunnableSuite() {}

    /**
     * The archive's name, without its extension, and its top folder's: the site, what it runs — the one suite or the
     * one test chosen, else {@code tests} — and the platform: {@code shop-Smoke-linux}.
     */
    static String name(Site site, List<SavedTest> tests, List<TestSuite> suites, Platform platform) {
        String what;
        if (suites.size() == 1 && tests.stream().allMatch(test -> suites.getFirst().tests().contains(test.name()))) what = suites.getFirst().name();
        else if (suites.isEmpty() && tests.size() == 1) what = tests.getFirst().name();
        else what = "tests";
        return site.id() + "-" + what + "-" + platform.id();
    }

    /**
     * Refuses parts that are missing, or that come without their licences: a suite carries a runtime, Node.js and
     * libraries only with the texts their licences ask to go with them. Says each part missing, and where it was looked for.
     */
    static void check(RunnableParts parts) {
        List<String> missing = new ArrayList<>();
        Platform platform = parts.platform();
        need(missing, parts.javaHome() == null ? null : parts.javaHome().resolve(platform.isWindows() ? "bin/java.exe" : "bin/java"), "the Java runtime");
        need(missing, parts.javaHome() == null ? null : parts.javaHome().resolve("legal/java.base/LICENSE"), "the Java runtime's licence");
        need(missing, parts.node(), "Node.js");
        need(missing, parts.nodeLicence(), "Node.js' licence");
        need(missing, parts.programJar(), "JTests' jar");
        need(missing, parts.licence(), "JTests' licence");
        need(missing, parts.notice(), "JTests' NOTICE");
        if (parts.licenceFolders().isEmpty()) missing.add("the licences of the libraries in JTests' jar");
        for (Path folder : parts.licenceFolders()) {
            if (!Files.isDirectory(folder)) missing.add("the licences of the libraries in JTests' jar (" + folder + ")");
        }
        if (!parts.licenceFolders().isEmpty() && parts.licenceFolders().stream().noneMatch(folder -> Files.isRegularFile(folder.resolve("README.md")))) {
            missing.add("licences/README.md, which says which licence is where");
        }
        if (parts.programJar() != null && !parts.programJar().getFileName().toString().endsWith(".jar")) {
            missing.add("JTests' jar (" + parts.programJar() + " is not one: JTests runs from its classes)");
        }
        if (!missing.isEmpty()) {
            throw new JTestsException("A ready-to-run suite cannot be made here: it carries the Java runtime, Node.js and JTests' jar, "
                    + "each with its licence, and this JTests lacks " + String.join("; ", missing) + ".");
        }
    }

    private static void need(List<String> missing, Path file, String what) {
        if (file == null) missing.add(what);
        else if (!Files.isRegularFile(file)) missing.add(what + " (" + file + ")");
    }

    /** Writes the archive into {@code file}: the parts, the compiled {@code classes}, the Java, the launcher, the README. */
    static void write(Path file, String name, Contents contents, Path classes, RunnableParts parts, String exportedOn) {
        Platform platform = parts.platform();
        String windowsSuffix = platform.isWindows() ? ".exe" : "";
        try (ArchiveOut archive = ArchiveOut.create(file, platform.isWindows())) {
            String top = name + "/";
            if (platform.isWindows()) archive.text(top + BATCH_LAUNCHER, batchLauncher(parts.mainClass()), true);
            else archive.text(top + SHELL_LAUNCHER, shellLauncher(parts.mainClass()), true);
            archive.text(top + "README.md", readme(contents, platform, exportedOn), false);
            archive.text(top + PROPERTIES, properties(contents, exportedOn), false);
            for (String className : contents.project().sources().keySet()) {
                archive.text(top + SOURCES + "/" + className + ".java", contents.project().sources().get(className), false);
            }
            if (Files.isDirectory(classes)) archive.tree(top + CLASSES, classes, path -> false);
            archive.file(top + "LICENSE", parts.licence(), false);
            archive.text(top + "NOTICE", notice(parts), false);
            archive.file(top + "licences/Apache-2.0.txt", parts.licence(), false);
            for (Path folder : parts.licenceFolders()) archive.tree(top + "licences", folder, path -> false);
            archive.file(top + "node/node" + windowsSuffix, parts.node(), true);
            archive.file(top + "node/LICENSE", parts.nodeLicence(), false);
            archive.file(top + JAR, parts.programJar(), false);
            archive.tree(top + "jre", parts.javaHome(), path -> RUNTIME_LEFT_OUT.contains(path.getName(0).toString())
                    || RUNTIME_LEFT_OUT.contains(path.toString().replace('\\', '/')));
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** What the main class reads: the title, the site and its address, the classes it runs, the test classes among them. */
    static String properties(Contents contents, String exportedOn) {
        Properties properties = new Properties();
        properties.setProperty("title", title(contents));
        properties.setProperty("site.name", contents.site().name());
        properties.setProperty("site.url", contents.site().url());
        properties.setProperty("classes", String.join(",", contents.classesRun()));
        properties.setProperty("tests", String.join(",", contents.testClasses()));
        properties.setProperty("jtests", Versions.JTESTS);
        properties.setProperty("exported", exportedOn);
        StringWriter text = new StringWriter();
        try {
            properties.store(text, "What run-tests runs, written by JTests: the main class reads it");
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return text.toString();
    }

    /** The suite's title when one suite is run, else the tests' requests or names. */
    private static String title(Contents contents) {
        ExportedProject.Contents project = contents.project();
        if (project.suites().size() == 1 && contents.classesRun().size() == 1) {
            TestSuite suite = project.suites().getFirst();
            return suite.title().isBlank() ? suite.name() : suite.title();
        }
        return String.join(", ", contents.classesRun());
    }

    /**
     * The Linux launcher: the variables Playwright and the tests read, then the main class on the runtime carried.
     * Playwright's driver runs on the Node.js carried and downloads no browser; the tests drive the browser that
     * {@code JTESTS_BROWSER_CHANNEL} names, else this computer's Chrome, else its Edge — or, that variable set empty
     * or {@code PLAYWRIGHT_BROWSERS_PATH} given, Playwright's own Chromium from there.
     */
    static String shellLauncher(String mainClass) {
        return """
                #!/bin/sh
                # Runs this ready-to-run suite's tests, exported from JTests: README.md says how, and what it needs.
                # Prints each step's result, writes reports/report.md, and exits 0 when every test passed, 1 otherwise.
                here=$(cd "$(dirname "$0")" && pwd)

                # Playwright's driver runs on the Node.js beside this script, and downloads no browser.
                export PLAYWRIGHT_NODEJS_PATH="$here/node/node"
                export PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1

                # The browser: the one %1$s names, else this computer's Chrome, else its Edge — where Playwright
                # looks for them. Set empty, with PLAYWRIGHT_BROWSERS_PATH, it is Playwright's own Chromium from there.
                if [ -z "${%1$s+set}" ]; then
                  if [ -x /opt/google/chrome/chrome ]; then
                    %1$s=chrome
                  elif [ -x /opt/microsoft/msedge/msedge ]; then
                    %1$s=msedge
                  elif [ -z "${PLAYWRIGHT_BROWSERS_PATH:-}" ]; then
                    echo "Neither Google Chrome nor Microsoft Edge is installed (/opt/google/chrome, /opt/microsoft/msedge):" >&2
                    echo "install one, or set %1$s (chrome or msedge)." >&2
                    exit 1
                  fi
                fi
                export %1$s

                # Where a failed step leaves its screenshot, and the report goes.
                export %2$s="${%2$s:-$here/reports}"

                # Passed on as they are set: %3$s (the site's address, else the one the tests were made
                # with), %4$s and %5$s (the login), %6$s=false (to watch), %7$s.
                exec "$here/jre/bin/java" -cp "$here/tests/classes:$here/%8$s" %9$s "$here/%10$s"
                """.formatted(TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR, TestEnvironment.SITE_URL, TestEnvironment.USERNAME,
                TestEnvironment.PASSWORD, TestEnvironment.HEADLESS, TestEnvironment.SLOW_MO, JAR, mainClass, PROPERTIES);
    }

    /**
     * The Windows launcher, as the Linux one but with no fallback to Playwright's own Chromium: its lines end in CRLF,
     * as cmd.exe reads them; the console in UTF-8 while the tests run, for the steps' marks, then as it was.
     */
    static String batchLauncher(String mainClass) {
        return """
                @echo off
                rem Runs this ready-to-run suite's tests, exported from JTests: README.md says how, and what it needs.
                rem Prints each step's result, writes reports\\report.md, and exits 0 when every test passed, 1 otherwise.
                setlocal
                set "HERE=%%~dp0"

                rem Playwright's driver runs on the Node.js beside this script, and downloads no browser.
                set "PLAYWRIGHT_NODEJS_PATH=%%HERE%%node\\node.exe"
                set "PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1"

                rem The browser: the one %1$s names, else this computer's Chrome, else its Edge,
                rem where Playwright looks for them.
                if defined %1$s goto browser
                if exist "%%LOCALAPPDATA%%\\Google\\Chrome\\Application\\chrome.exe" goto chrome
                if exist "%%ProgramFiles%%\\Google\\Chrome\\Application\\chrome.exe" goto chrome
                if exist "%%ProgramFiles(x86)%%\\Google\\Chrome\\Application\\chrome.exe" goto chrome
                if exist "%%LOCALAPPDATA%%\\Microsoft\\Edge\\Application\\msedge.exe" goto msedge
                if exist "%%ProgramFiles%%\\Microsoft\\Edge\\Application\\msedge.exe" goto msedge
                if exist "%%ProgramFiles(x86)%%\\Microsoft\\Edge\\Application\\msedge.exe" goto msedge
                echo Neither Google Chrome nor Microsoft Edge is installed: install one, or set %1$s (chrome or msedge). 1>&2
                exit /b 1
                :chrome
                set "%1$s=chrome"
                goto browser
                :msedge
                set "%1$s=msedge"
                :browser

                rem Where a failed step leaves its screenshot, and the report goes.
                if not defined %2$s set "%2$s=%%HERE%%reports"

                rem Passed on as they are set: %3$s (the site's address, else the one the tests were made
                rem with), %4$s and %5$s (the login), %6$s=false (to watch), %7$s.
                for /f "tokens=2 delims=:." %%%%c in ('chcp') do set "CODEPAGE=%%%%c"
                chcp 65001 >nul
                "%%HERE%%jre\\bin\\java.exe" -cp "%%HERE%%tests\\classes;%%HERE%%%8$s" %9$s "%%HERE%%%10$s"
                set "STATUS=%%ERRORLEVEL%%"
                if defined CODEPAGE chcp %%CODEPAGE%% >nul
                exit /b %%STATUS%%
                """.formatted(TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR, TestEnvironment.SITE_URL, TestEnvironment.USERNAME,
                TestEnvironment.PASSWORD, TestEnvironment.HEADLESS, TestEnvironment.SLOW_MO, JAR, mainClass, PROPERTIES.replace('/', '\\'))
                .replace("\n", "\r\n");
    }

    private static String readme(Contents contents, Platform platform, String exportedOn) {
        Site site = contents.site();
        String name = oneLine(site.name());
        boolean windows = platform.isWindows();
        String launcher = windows ? BATCH_LAUNCHER : "./" + SHELL_LAUNCHER;
        StringBuilder classes = new StringBuilder("| Class | What |\n|---|---|\n");
        for (TestSuite suite : contents.project().suites()) {
            classes.append("| `").append(suite.name()).append("` | a suite: ").append(cell(suite.title())).append(" — ")
                    .append(String.join(", ", suite.tests())).append(" |\n");
        }
        for (SavedTest test : contents.project().tests()) {
            classes.append("| `").append(test.name()).append("` | ").append(test.writtenByHand() ? "written by hand" : cell(test.request()))
                    .append(test.editedByHand() ? " (edited by hand)" : "").append(" |\n");
        }
        String run = windows ? """
                Unzip the folder, open a Command Prompt in it, and run:

                ```
                set %1$s=alice
                set %2$s=...
                run-tests.bat
                ```

                Or double-click `run-tests.bat`: the window closes when it ends, so a Command Prompt shows more.
                """.formatted(TestEnvironment.USERNAME, TestEnvironment.PASSWORD) : """
                Unpack it, and run the launcher from anywhere:

                ```
                tar -xzf %1$s.tar.gz
                cd %1$s
                %2$s=alice %3$s=... ./run-tests.sh
                ```
                """.formatted(fileName(contents, platform), TestEnvironment.USERNAME, TestEnvironment.PASSWORD);
        String example = windows ? "set " + TestEnvironment.SITE_URL + "=https://test.example.com/\nrun-tests.bat"
                : TestEnvironment.SITE_URL + "=https://test.example.com/ ./run-tests.sh";
        return """
                # The tests of %1$s, ready to run

                Exported from JTests %2$s on %3$s: tests of %1$s (%4$s), compiled, with what runs them — a Java
                runtime, Node.js for Playwright's driver, and JTests' runner. Nothing to install but a browser: **Google
                Chrome or Microsoft Edge**. Made for **%5$s** only: the runtime and Node.js it carries are that platform's.

                %6$s
                ## Run them

                %7$s
                It prints each step's result as it ends — `✓ 3. Open the orders`, `✗ 5. Save the order — why` —, then the
                totals. It runs the suites, then the tests no suite holds: each test once.

                ## What it tells

                | Exit code | When |
                |---|---|
                | `0` | every test passed |
                | `1` | a test failed or did not run, or the tests could not run (no browser, a site that does not answer…) |

                `reports/report.md` sums the run up, as a bug report: for each failed test, the step that failed and why,
                beside the screenshot of the page when it failed (`reports/<Test>-step-<n>.png`). A run replaces the last
                one's report and screenshots. A CI job can run it as it is, and keep `reports/`.

                ## Its environment

                | Variable | What |
                |---|---|
                | `%8$s` | the site's address, to test another environment: each test opens it, and goes to each of the site's pages at its path there. Unset: the address the tests were made with, %4$s |
                | `%9$s`, `%10$s` | the site's login, for a test that logs in: this folder holds none |
                | `%11$s=false` | shows the browser (the tests run without a window by default); a test that logs in by hand needs it |
                | `%12$s=%13$s` | milliseconds between actions, to watch them |
                | `%14$s=chrome` or `msedge` | the browser to drive; by default Chrome if it is installed, else Edge |
                | `%15$s=<folder>` | where the report and the screenshots go, instead of `reports/` |

                To test another environment:

                ```
                %16$s
                ```

                ## What it carries

                | Path | What |
                |---|---|
                | `%17$s` | the launcher |
                | `tests/` | the tests and suites, compiled (`classes/`), their Java (`java/`), and what runs (`run.properties`) |
                | `jtests.jar` | JTests' runner, with Playwright for Java and JUnit |
                | `jre/` | a Java runtime, Eclipse Temurin |
                | `node/` | Node.js, which Playwright's driver runs on |
                | `licences/`, `jre/legal/`, `node/LICENSE` | their licences |

                ## Licences

                The tests are yours, under the terms you choose. What runs them is third-party software, each under its own
                licence, carried unmodified: `NOTICE` lists them, with their sources; `licences/` holds the licence texts of
                the libraries in `jtests.jar` (`licences/README.md` says which is where); `jre/legal/` the Java runtime's
                (the GNU GPL v2 with the Classpath exception); `node/LICENSE` Node.js' (MIT, with what it embeds). JTests
                itself is under the Apache License 2.0 (`LICENSE`). No browser is carried: it drives the Chrome or Edge
                installed on the computer.

                Google Chrome, Microsoft Edge, Playwright, JUnit, Java, Temurin and Node.js are trademarks of their respective
                owners; neither these tests nor JTests is affiliated with or endorsed by them.
                """.formatted(name, Versions.JTESTS, exportedOn, site.url(), platform.shown(), classes, run,
                TestEnvironment.SITE_URL, TestEnvironment.USERNAME, TestEnvironment.PASSWORD, TestEnvironment.HEADLESS,
                TestEnvironment.SLOW_MO, TestEnvironment.WATCHED_SLOW_MO, TestEnvironment.CHANNEL, TestEnvironment.REPORT_DIR,
                example, launcher);
    }

    /** The archive's top folder as the README's commands name it. */
    private static String fileName(Contents contents, Platform platform) {
        return name(contents.site(), contents.project().tests(), contents.project().suites(), platform);
    }

    private static String cell(String text) { return oneLine(text).replace("|", "\\|"); }

    private static String oneLine(String text) { return text == null ? "" : text.replaceAll("[\\r\\n\\u2028\\u2029\\u0085]+", " ").strip(); }
}
