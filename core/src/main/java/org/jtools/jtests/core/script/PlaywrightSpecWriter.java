package org.jtools.jtests.core.script;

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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.OneLine;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.RunNumber;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * Writes a plan Build made as a Playwright Test spec in TypeScript ({@code @playwright/test}): the same test as
 * {@link JUnitTestWriter}'s JUnit class, for a project of its own outside JTests, one serial {@code describe}
 * sharing a page between its tests, one per step. Written by JTests from validated steps — never by a model — every
 * text quoted as a TypeScript literal. Same environment as the Java test ({@link TestEnvironment}): the site's address
 * and login read here, how the browser runs read by the project's {@code playwright.config.ts}.
 */
public final class PlaywrightSpecWriter {

    private static final Pattern PLACEHOLDER = Pattern.compile(Pattern.quote(BrowserStep.USERNAME) + "|" + Pattern.quote(BrowserStep.PASSWORD)
            + "|" + Pattern.quote(BrowserStep.RUN));
    /** The spec's number of this run: in a value where the plan has {@link BrowserStep#RUN}. */
    private static final String RUN_NUMBER = "RUN_NUMBER";
    private static final String BODY = "    ";
    /** How a goto to a page of the site starts: its path on the site's origin, wherever the site is. */
    private static final String TO_A_PAGE_OF_THE_SITE = "await page.goto(onTheSite(";
    /** How a value read from the site's login starts: the spec's {@code login} function. */
    private static final String READS_LOGIN = "login(";

    private PlaywrightSpecWriter() {}

    /** The spec's login, tried again once the site takes logins again, as the Java test's. */
    private static final String LOG_IN = """

                /** The seconds the site asked to wait when it answered 429, too many requests; 0 while it has not. */
                let refusedFor = 0;
                /** Whether the page itself was that answer: it shows no login form, yet nobody is logged in. */
                let pageRefused = false;

                /** Notes a 429, too many requests, that can be the login's: the page itself, or what it sends to its own site. */
                function heedTooManyRequests(response: Response) {
                    const thePage = response.request().isNavigationRequest() && response.frame() === page.mainFrame();
                    if (thePage) pageRefused = response.status() === 429;
                    if (response.status() !== 429 || (!thePage && (response.request().method() === 'GET' || siteOf(response.url()) !== siteOf(page.url())))) return;
                    const asked = (response.headers()['retry-after'] ?? '').trim();
                    refusedFor = /^[1-9][0-9]{0,5}$/.test(asked) ? Number(asked) : %d;
                }

                /** The end of an address's host: www.shop.example and api.shop.example are one site. */
                function siteOf(url: string): string {
                    return new URL(url).hostname.split('.').slice(-2).join('.');
                }

                /**
                 * Logs in; when the site answers 429 — many take so many logins a minute —, waits as long as it asks and
                 * tries again. A login refused without that answer is never tried again.
                 */
                async function logIn(attempt: () => Promise<void>) {
                    for (let waits = 0; ; waits++) {
                        if (!pageRefused) {
                            refusedFor = 0; // what the site refused before says nothing of this login
                            try {
                                await attempt();
                                if (!pageRefused) return;
                            } catch (failure) {
                                if (refusedFor === 0) throw failure;
                            }
                        }
                        if (waits === %d || refusedFor > %d) {
                            throw new Error('The site takes no login for now: it answers 429, too many requests, and asks to wait '
                                + refusedFor + ' s. Run fewer tests at once, or run them later.');
                        }
                        console.log('The site takes no login for now (429, too many requests): waiting ' + refusedFor + ' s, then logging in again.');
                        // the wait is the site's: the step has its own time again after it
                        test.setTimeout(test.info().timeout + (refusedFor + 31) * 1000);
                        await page.waitForTimeout((refusedFor + 1) * 1000);
                        await page.goto(SITE_URL);
                    }
                }
            """;

    /** The spec's file name in a project's {@code tests} folder: the test's class name, as Playwright Test finds a spec. */
    public static String fileName(String className) { return className + ".spec.ts"; }

    /**
     * The spec: a page opened once for the file, then one test per step, in order — opening the site (step 1), the
     * login when there is one (step 2), then the plan's steps — each titled after its step. A step that fails leaves
     * a screenshot of the page in the report, and the steps after it are skipped. A test that logs in by hand is
     * skipped whole without a window: the Inspector, which waits for the login, needs one.
     */
    public static String write(TestPlan test) {
        List<TestStep> steps = new ArrayList<>();
        List<String> opening = new ArrayList<>();
        opening.add("await page.goto(SITE_URL);");
        steps.add(new TestStep(TestPlan.OPEN_STEP, "Open " + test.url(), opening));
        List<String> login = new ArrayList<>();
        if (test.loginByHand()) {
            login.add("// with the browser shown, Playwright's Inspector waits for the login by hand, for as long as it takes");
            login.add("test.setTimeout(0);");
            login.add("await page.pause();");
        } else if (!test.loginSteps().isEmpty()) {
            login.add("// with " + TestEnvironment.USERNAME + " and " + TestEnvironment.PASSWORD + " from the environment, then until it is done");
            login.add("await logIn(async () => {");
            for (BrowserStep step : test.loginSteps()) login.add(BODY + statement(step, test.origin()));
            // a page whose scripts draw its login form shows none for a moment, a refused login's included: the form
            // must stay gone, as the browser's login waited for it
            login.add(BODY + "await page.waitForTimeout(" + JUnitTestWriter.LOGIN_GONE_FOR_MS + ");");
            login.add(BODY + "await expect(page.locator(" + literal(JUnitTestWriter.PASSWORD_FIELD) + ")).toHaveCount(0);");
            login.add("});");
        }
        List<String> start = new ArrayList<>();
        if (test.start() != null) {
            start.add("// " + comment(test.start().caption()));
            start.add(statement(test.start(), test.origin()));
        }
        if (test.hasLogin()) {
            login.addAll(start);
            steps.add(new TestStep(TestPlan.LOGIN_STEP, test.loginByHand() ? "Log in by hand" : "Log in", login));
        } else {
            opening.addAll(start);
        }
        for (int i = 0; i < test.steps().size(); i++) {
            PlanStep step = test.steps().get(i);
            List<String> lines = new ArrayList<>();
            lines.add(statement(step.action(), test.origin()));
            if (step.expected() != null) {
                lines.add("// expected: " + comment(step.expected().caption()));
                lines.add(statement(step.expected()));
            }
            steps.add(new TestStep(test.stepNumber(i), step.action().caption(), lines));
        }
        StringBuilder source = new StringBuilder();
        source.append("// A test written by JTests").append(test.request().isBlank() ? "" : ": " + comment(test.request())).append('\n');
        source.append("//\n");
        source.append("// Playwright Test (@playwright/test), one test per step, run in order. Its environment:\n");
        source.append("//   ").append(TestEnvironment.SITE_URL).append("=<address>   the site's address, when it is not ")
                .append(comment(test.url().toString())).append(": its pages keep their paths\n");
        if (!test.loginSteps().isEmpty()) {
            source.append("//   ").append(TestEnvironment.USERNAME).append(", ").append(TestEnvironment.PASSWORD).append("   the login of ")
                    .append(comment(test.url().getScheme() + "://" + test.url().getRawAuthority())).append('\n');
        }
        source.append("//   ").append(TestEnvironment.HEADLESS).append("=false, ").append(TestEnvironment.SLOW_MO).append(", ")
                .append(TestEnvironment.CHANNEL).append("   how the browser runs: playwright.config.ts\n");
        source.append("import { test, expect, type Page" + (test.loginByHand() || test.loginSteps().isEmpty() ? "" : ", type Response") + " } from '@playwright/test';\n\n");
        source.append("/** The site's address: ").append(TestEnvironment.SITE_URL).append(" when it is set, else the address the test was made with. */\n");
        source.append("const SITE_URL = process.env.").append(TestEnvironment.SITE_URL).append("?.trim() || ").append(literal(test.url().toString())).append(";\n\n");
        if (uses(steps, RUN_NUMBER)) {
            source.append("/** A number drawn at each run: what the test creates has a name the site does not hold yet. */\n");
            source.append("const ").append(RUN_NUMBER).append(" = String(").append(RunNumber.FROM).append(" + Math.floor(Math.random() * ")
                    .append(RunNumber.BELOW - RunNumber.FROM).append("));\n\n");
        }
        source.append("test.describe(").append(literal(test.request().isBlank() ? test.className() : OneLine.of(test.request()))).append(", () => {\n");
        source.append(BODY).append("// one page for every step, in order: a step that does not pass skips the steps after it\n");
        source.append(BODY).append("test.describe.configure({ mode: 'serial' });\n");
        if (test.loginByHand()) {
            source.append(BODY).append("test.skip(process.env.").append(TestEnvironment.HEADLESS).append(" !== 'false', ")
                    .append(literal("logs in by hand: run it with " + TestEnvironment.HEADLESS + "=false")).append(");\n");
        }
        boolean logsIn = !test.loginByHand() && !test.loginSteps().isEmpty();
        source.append("""

                    let page: Page;

                    test.beforeAll(async ({ browser }) => {
                        page = await browser.newPage();
                %s    });

                    test.afterAll(async () => {
                        await page?.close();
                    });

                    /** A step that did not pass leaves a screenshot of the page in the report. */
                    test.afterEach(async ({}, testInfo) => {
                        if (testInfo.status === testInfo.expectedStatus || !page) return;
                        // the page may be gone with the failure: the report then goes without its picture
                        const screenshot = await page.screenshot().catch(() => undefined);
                        if (screenshot) await testInfo.attach('screenshot', { body: screenshot, contentType: 'image/png' });
                    });
                """.formatted(logsIn ? "        page.on('response', heedTooManyRequests);\n" : ""));
        if (logsIn) source.append(LOG_IN.formatted(LoginLimit.WAIT_SECONDS, LoginLimit.MOST_WAITS, LoginLimit.LONGEST_WAIT_SECONDS));
        for (TestStep step : steps) {
            source.append('\n');
            source.append(BODY).append("test(").append(literal(step.number() + ". " + OneLine.of(step.caption()))).append(", async () => {\n");
            for (String line : step.lines()) source.append(BODY).append(BODY).append(line).append('\n');
            source.append(BODY).append("});\n");
        }
        source.append("});\n");
        if (uses(steps, READS_LOGIN)) {
            source.append("""

                    /** The site's login, from the environment: this file holds none. */
                    function login(variable: string): string {
                        const value = process.env[variable];
                        if (!value) throw new Error(variable + ' is not set: this test reads the site\\'s login from the environment.');
                        return value;
                    }
                    """);
        }
        if (uses(steps, TO_A_PAGE_OF_THE_SITE)) source.append(onTheSite(test));
        return source.toString();
    }

    /** Whether a statement of these steps holds that text. */
    private static boolean uses(List<TestStep> steps, String text) {
        return steps.stream().anyMatch(step -> step.lines().stream().anyMatch(line -> line.contains(text)));
    }

    /**
     * The spec's {@code onTheSite}: a page's path on the origin of the site's address. Where the test was made, the
     * site may have answered on another origin than its address's — redirected to https, or to its www. —: while the
     * address is there, the pages are on the origin it answered on, so that the test goes where it went.
     */
    private static String onTheSite(TestPlan test) {
        StringBuilder function = new StringBuilder("""

                /** A page of the site: its path, on the origin of the site's address — the same page, wherever the site is. */
                function onTheSite(path: string): string {
                    const origin = new URL(SITE_URL).origin;
                """);
        URI madeAt = WebAddress.originOf(test.url());
        if (madeAt.equals(test.origin())) {
            function.append(BODY).append("return origin + path;\n");
        } else {
            function.append(BODY).append("// where the test was made, the site answered on another origin, once redirected: its pages are there\n");
            function.append(BODY).append("return (origin === new URL(").append(literal(madeAt.toString())).append(").origin ? ")
                    .append(literal(test.origin().toString())).append(" : origin) + path;\n");
        }
        return function.append("}\n").toString();
    }

    /** A step of the spec: its number, its caption, its statements. */
    private record TestStep(int number, String caption, List<String> lines) {}

    /**
     * One step as one statement, a goto on the site's {@code origin} written as its path on the site's origin
     * wherever the site is ({@code onTheSite}); a goto elsewhere, or with no origin given, as it is.
     */
    static String statement(BrowserStep step, URI origin) {
        String path = step.action() == StepAction.NAVIGATE ? WebAddress.pathOn(step.value(), origin) : null;
        return path == null ? statement(step) : TO_A_PAGE_OF_THE_SITE + valueExpression(path) + "));";
    }

    /** One step as one statement, a goto to its address as it is. */
    static String statement(BrowserStep step) {
        return switch (step.action()) {
            case NAVIGATE -> "await page.goto(" + valueExpression(step.value()) + ");";
            case CLICK -> "await " + locator(step.target()) + ".click();";
            case FILL -> "await " + locator(step.target()) + ".fill(" + valueExpression(step.value()) + ");";
            case SELECT -> "await " + locator(step.target()) + ".selectOption(" + valueExpression(step.value()) + ");";
            case TICK -> "await " + locator(step.target()) + ".check();";
            case UNTICK -> "await " + locator(step.target()) + ".uncheck();";
            case PRESS -> "await " + locator(step.target()) + ".press(" + literal(step.value()) + ");";
            case HOVER -> "await " + locator(step.target()) + ".hover();";
            case EXPECT_VISIBLE -> "await expect(" + locator(step.target()) + ").toBeVisible();";
            case EXPECT_TEXT -> "await expect(" + locator(step.target()) + ").toContainText(" + valueExpression(step.value()) + ");";
            case EXPECT_VALUE -> "await expect(" + locator(step.target()) + ").toHaveValue(" + valueExpression(step.value()) + ");";
            case EXPECT_SELECTED -> "await expect(" + locator(step.target()) + ".locator('option:checked').first()).toHaveText(" + valueExpression(step.value()) + ");";
            case EXPECT_TITLE -> "await expect(page).toHaveTitle(" + valueExpression(step.value()) + ");";
            case EXPECT_TICKED -> "await expect(" + locator(step.target()) + ").toBeChecked();";
            case EXPECT_UNTICKED -> "await expect(" + locator(step.target()) + ").not.toBeChecked();";
        };
    }

    /** The target as Playwright finds it, exact names, the first match: what the browser module and the Java test do too. */
    static String locator(Target target) {
        String text = valueExpression(target.text());
        String found = switch (target.kind()) {
            case ROLE -> "page.getByRole(" + literal(target.role().toLowerCase(Locale.ROOT)) + ", { name: " + text + ", exact: true })";
            case LABEL -> "page.getByLabel(" + text + ", { exact: true })";
            case TEXT -> "page.getByText(" + text + ", { exact: true })";
            case PLACEHOLDER -> "page.getByPlaceholder(" + text + ", { exact: true })";
            case TEST_ID -> "page.getByTestId(" + text + ")";
            case CSS -> "page.locator(" + text + ")";
        };
        return found + ".first()";
    }

    /**
     * A value as a TypeScript expression: literals joined with the environment's login and password, and the run's
     * number, where its placeholders are.
     */
    static String valueExpression(String value) {
        List<String> parts = new ArrayList<>();
        Matcher placeholder = PLACEHOLDER.matcher(value);
        int from = 0;
        while (placeholder.find()) {
            if (placeholder.start() > from) parts.add(literal(value.substring(from, placeholder.start())));
            parts.add(placeholder.group().equals(BrowserStep.RUN) ? RUN_NUMBER
                    : READS_LOGIN + literal(placeholder.group().equals(BrowserStep.USERNAME) ? TestEnvironment.USERNAME : TestEnvironment.PASSWORD) + ")");
            from = placeholder.end();
        }
        if (from < value.length() || parts.isEmpty()) parts.add(literal(value.substring(from)));
        return String.join(" + ", parts);
    }

    /**
     * A TypeScript string literal of any text, in single quotes. Control characters, the line and paragraph
     * separators and every surrogate are escapes — a module allows no octal escape, and a lone surrogate has no UTF-8
     * —, so that no text ends its literal, nor its line.
     */
    static String literal(String text) {
        StringBuilder out = new StringBuilder("'");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\'' -> out.append("\\'");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x7f) out.append(String.format(Locale.ROOT, "\\x%02x", (int) c));
                    else if (c == ' ' || c == ' ' || Character.isSurrogate(c)) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('\'').toString();
    }

    /** A text on one line of a {@code //} comment: every line terminator TypeScript knows as a space. */
    static String comment(String text) {
        return OneLine.of(text);
    }
}
