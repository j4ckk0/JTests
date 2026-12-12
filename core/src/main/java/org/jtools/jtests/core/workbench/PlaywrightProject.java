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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.PlaywrightSpecWriter;
import org.jtools.jtests.core.script.TestEnvironment;

/**
 * A site's tests as a Playwright Test project in TypeScript, to run with {@code npx playwright test} outside JTests:
 * each test's spec written from its plan ({@link PlaywrightSpecWriter}) in {@code tests}, a {@code package.json} naming
 * {@code @playwright/test} at the minor version of the Playwright JTests drives ({@link #playwrightTest()}), a
 * {@code playwright.config.ts} that reads JTests' environment and makes each suite a project, and a README. Only the
 * tests JTests wrote from their plan go: Java written or edited by hand cannot be written again in another language.
 * It holds no login, and no library: npm downloads them.
 */
final class PlaywrightProject {

    static final String TESTS = "tests/";
    /** The project of the tests no suite holds: not a Java name, so that no suite has it. */
    static final String OTHER_TESTS = "other-tests";
    /** The types of Node.js's own modules, which the specs read the environment with: an editor checks them. */
    static final String NODE_TYPES = "^20.0.0";

    /**
     * The versions of Playwright Test npm may install: those of the minor version of the Playwright JTests drives,
     * {@code ~1.65.0} — npm's patches are not Playwright for Java's, which may have none of the same number.
     */
    static String playwrightTest() {
        String[] version = Versions.PLAYWRIGHT.split("\\.");
        return "~" + version[0] + "." + version[1] + ".0";
    }

    /** What a project holds: the site, the suites, and each test's plan in the order chosen. */
    record Contents(Site site, List<TestSuite> suites, List<TestPlan> plans) {

        /** The tests no suite holds: run once by a project of their own. */
        List<String> otherTests() {
            return plans.stream().map(TestPlan::className).filter(test -> suites.stream().noneMatch(suite -> suite.tests().contains(test))).toList();
        }
    }

    private PlaywrightProject() {}

    /** The project's files, by their path in it: npm's, the configuration, the README, the specs. */
    static Map<String, String> files(Contents contents, String exportedOn) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("package.json", packageJson(contents));
        files.put("playwright.config.ts", config(contents));
        files.put(".gitignore", "node_modules/\ntest-results/\nplaywright-report/\n");
        files.put("README.md", readme(contents, exportedOn));
        for (TestPlan plan : contents.plans()) files.put(TESTS + PlaywrightSpecWriter.fileName(plan.className()), PlaywrightSpecWriter.write(plan));
        return files;
    }

    /** npm's file: no text of the site in it, only its id, which is a folder name already, and Java names. */
    private static String packageJson(Contents contents) {
        StringBuilder scripts = new StringBuilder("    \"test\": \"playwright test\"");
        for (TestSuite suite : contents.suites()) {
            scripts.append(",\n    \"test:").append(suite.name()).append("\": \"playwright test --project=").append(suite.name()).append('"');
        }
        scripts.append(",\n    \"report\": \"playwright show-report\"");
        return """
                {
                  "name": "%s",
                  "version": "1.0.0",
                  "private": true,
                  "description": "Tests exported from JTests %s: Playwright Test, in TypeScript (README.md)",
                  "scripts": {
                %s
                  },
                  "devDependencies": {
                    "@playwright/test": "%s",
                    "@types/node": "%s"
                  }
                }
                """.formatted(ExportedProject.artifact(contents.site()), Versions.JTESTS, scripts, playwrightTest(), NODE_TYPES);
    }

    private static String config(Contents contents) {
        List<String> projects = new ArrayList<>();
        for (TestSuite suite : contents.suites()) projects.add(project(suite.name(), suite.tests()));
        List<String> others = contents.otherTests();
        if (!others.isEmpty()) projects.add(project(OTHER_TESTS, others));
        return """
                // The tests of a site, exported from JTests %s: Playwright Test, in TypeScript (README.md).
                import { defineConfig } from '@playwright/test';

                export default defineConfig({
                    testDir: 'tests',
                    // one test at a time, as JTests runs them: raise it once the site takes tests side by side
                    workers: 1,
                    reporter: [['list'], ['html', { open: 'never' }]],
                    use: {
                        // %s=false shows the browser; %s=%s slows each action down, to watch it
                        headless: process.env.%s !== 'false',
                        launchOptions: { slowMo: Number(process.env.%s) || 0 },
                        // %s=chrome or msedge: this computer's browser, rather than the Chromium Playwright downloads
                        channel: process.env.%s || undefined,
                    },
                    // the suites, then the tests no suite holds: npx playwright test runs each test once, and
                    // npx playwright test --project=<suite> one suite
                    projects: [
                %s
                    ],
                });
                """.formatted(Versions.JTESTS, TestEnvironment.HEADLESS, TestEnvironment.SLOW_MO, TestEnvironment.WATCHED_SLOW_MO,
                TestEnvironment.HEADLESS, TestEnvironment.SLOW_MO, TestEnvironment.CHANNEL, TestEnvironment.CHANNEL, String.join("\n", projects));
    }

    /** A project of the configuration: its name, and its tests' specs. */
    private static String project(String name, List<String> tests) {
        return "        { name: '" + name + "', testMatch: [" + tests.stream().map(test -> "'**/" + PlaywrightSpecWriter.fileName(test) + "'")
                .collect(Collectors.joining(", ")) + "] },";
    }

    private static String readme(Contents contents, String exportedOn) {
        String name = oneLine(contents.site().name());
        StringBuilder specs = new StringBuilder("| Spec | What |\n|---|---|\n");
        for (TestPlan plan : contents.plans()) {
            specs.append("| `").append(TESTS).append(PlaywrightSpecWriter.fileName(plan.className())).append("` | ")
                    .append(cell(plan.request().isBlank() ? plan.className() : plan.request())).append(" |\n");
        }
        StringBuilder projects = new StringBuilder();
        for (TestSuite suite : contents.suites()) {
            projects.append("- `").append(suite.name()).append("`, a suite: ").append(cell(suite.title())).append(" — ")
                    .append(String.join(", ", suite.tests())).append('\n');
        }
        if (!contents.otherTests().isEmpty()) {
            projects.append("- `").append(OTHER_TESTS).append("`: the tests no suite holds — ").append(String.join(", ", contents.otherTests())).append('\n');
        }
        String example = contents.plans().getLast().className();
        String suiteExample = contents.suites().isEmpty() ? OTHER_TESTS : contents.suites().getFirst().name();
        return """
                # The tests of %s

                Exported from JTests %s on %s: tests of %s (%s), as Playwright Test specs in TypeScript. They are yours,
                under the terms you choose.

                %s
                Each spec is one test, its steps in order — opening the site, the login, then each step and its expected
                result —, each step a test of its own: a step that does not pass skips the steps after it, and leaves a
                screenshot of the page in the report.

                ## Run them

                With Node.js 20 or later:

                ```
                npm install                                 # Playwright Test, into node_modules
                npx playwright install chromium             # the browser it drives (or %s=chrome, below)
                npx playwright test                         # the suites, then the tests no suite holds: each test once
                npx playwright test --project=%s
                npx playwright test %s
                npx playwright show-report                  # the last run's report, its failures' screenshots in it
                ```

                `playwright.config.ts` makes a project of each suite, and one of the tests no suite holds:

                %s
                A test you add goes in a project's `testMatch`. A project runs its specs one at a time, in their files'
                alphabetical order rather than the suite's, and each spec's steps in order: each test opens the site on its
                own, so the order of the tests does not change what they check.

                ## Their environment

                | Variable | What |
                |---|---|
                | `%s=https://test.example.com/` | the site's address: each test opens it, and goes to each of the site's pages at its path there. Unset: the address the test was made with, %s |
                | `%s`, `%s` | the site's login, for a test that logs in: this project holds none |
                | `%s=false` | shows the browser (a test runs without a window by default); a test that logs in by hand needs it — Playwright's Inspector waits while you log in — and is skipped without it |
                | `%s=%s` | milliseconds between actions, to watch it |
                | `%s=chrome` (or `msedge`) | this computer's Chrome or Edge, rather than the Chromium Playwright downloads |

                ## Browsers

                `npx playwright install chromium` downloads the browser Playwright drives into its cache (`~/.cache/ms-playwright`
                on Linux, `%%USERPROFILE%%\\AppData\\Local\\ms-playwright` on Windows, `~/Library/Caches/ms-playwright` on macOS).
                With `%s=chrome` or `msedge`, the tests drive this computer's Chrome or Edge instead, and need no download.

                ## Third parties

                This project carries no library: npm downloads them as it installs.

                - Playwright Test (`@playwright/test` %s, with `playwright` and `playwright-core`), under the
                  Apache License 2.0 — https://github.com/microsoft/playwright
                - The types of Node.js (`@types/node`, from DefinitelyTyped, with `undici-types`), under the MIT License —
                  https://github.com/DefinitelyTyped/DefinitelyTyped, https://github.com/nodejs/undici

                The browsers Playwright downloads are under their owners' terms. Playwright, TypeScript, Node.js, npm, Chrome and
                Edge are trademarks of their respective owners; neither this project nor JTests is affiliated with or endorsed by
                them.
                """.formatted(name, Versions.JTESTS, exportedOn, name, contents.site().url(), specs, TestEnvironment.CHANNEL, suiteExample, example,
                projects, TestEnvironment.SITE_URL, contents.site().url(), TestEnvironment.USERNAME, TestEnvironment.PASSWORD, TestEnvironment.HEADLESS,
                TestEnvironment.SLOW_MO, TestEnvironment.WATCHED_SLOW_MO, TestEnvironment.CHANNEL, TestEnvironment.CHANNEL, playwrightTest());
    }

    /** A text in a Markdown table's cell: on one line, its bars escaped. */
    private static String cell(String text) { return oneLine(text).replace("|", "\\|"); }

    private static String oneLine(String text) { return text == null ? "" : text.replaceAll("[\\r\\n\\u2028\\u2029\\u0085]+", " ").strip(); }
}
