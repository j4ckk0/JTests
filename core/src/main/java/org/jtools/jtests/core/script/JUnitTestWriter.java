package org.jtools.jtests.core.script;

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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.OneLine;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.RunNumber;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * Writes a plan Build made as a JUnit 5 test class for Playwright for Java: a browser opened for the class, then one test
 * per step — opening the site; the login as Build did it, its form then checked gone; each step's action and its
 * expected result, the checks as Playwright assertions —, so that a run tells which step did not pass. Written by
 * JTests from validated steps — never by a model — every text quoted as a Java literal. The site's address, its login
 * and how to run come from the environment ({@link TestEnvironment}); targets are found as the browser module finds
 * them.
 */
public final class JUnitTestWriter {

    /** The field whose absence says the login went through: the browser's login and the test's look for the same. */
    public static final String PASSWORD_FIELD = "input[type=password]:visible";
    /** How long the login form must stay gone for the login to count as done: as long as the browser's login waits. */
    public static final long LOGIN_GONE_FOR_MS = 1_500;
    /**
     * A site that answers 429, too many requests, as its tests log in one after the other: how long it is left alone
     * when it does not say, the longest it is waited for, and how many times. Nothing else has a login tried again: a
     * wrong password sent again and again could lock the account.
     */
    static final int LOGIN_WAIT_SECONDS = 60, LONGEST_LOGIN_WAIT_SECONDS = 120, MOST_LOGIN_WAITS = 2;
    private static final Pattern PLACEHOLDER = Pattern.compile(Pattern.quote(BrowserStep.USERNAME) + "|" + Pattern.quote(BrowserStep.PASSWORD)
            + "|" + Pattern.quote(BrowserStep.RUN));
    /** The generated class's number of this run: in a value where the plan has {@link BrowserStep#RUN}. */
    private static final String RUN_NUMBER = "RUN_NUMBER";
    private static final String BODY = "        ";
    /** What the browser told that a failed test keeps: its last lines. */
    static final int TOLD_LINES = 200;
    private static final Pattern STEP_METHOD = Pattern.compile("step(\\d+)");
    /** How a navigate to a page of the site starts: its path on the site's origin, wherever the site is. */
    private static final String TO_A_PAGE_OF_THE_SITE = "page.navigate(onTheSite(";

    /** The generated class's login, tried again once the site takes logins again; its waits' seconds and number to fill in. */
    private static final String LOG_IN = """

                /** Notes a 429, too many requests, that can be the login's: the page itself, or what it sends to its own site. */
                void heedTooManyRequests(com.microsoft.playwright.Response response) {
                    boolean thePage = response.request().isNavigationRequest() && response.frame().parentFrame() == null;
                    if (thePage) pageRefused = response.status() == 429;
                    if (response.status() != 429 || !thePage && (response.request().method().equals("GET") || !siteOf(response.url()).equals(siteOf(page.url())))) return;
                    String asked = response.headers().get("retry-after");
                    refusedFor = asked != null && asked.strip().matches("[1-9]\\\\d{0,5}") ? Integer.parseInt(asked.strip()) : %d;
                }

                /** The end of an address's host: www.shop.example and api.shop.example are one site. */
                static String siteOf(String url) {
                    String host = url.replaceFirst("^[a-zA-Z]+://(?:[^/?#]*@)?([^/?#:]*).*$", "$1");
                    return host.replaceFirst("^.*\\\\.(?=[^.]+\\\\.[^.]+$)", "");
                }

                /**
                 * Logs in; when the site answers 429 — many take so many logins a minute —, waits as long as it asks and
                 * tries again. A login refused without that answer is never tried again.
                 */
                void logIn(Runnable attempt) {
                    for (int waits = 0; ; waits++) {
                        if (!pageRefused) {
                            refusedFor = 0; // what the site refused before says nothing of this login
                            try {
                                attempt.run();
                                if (!pageRefused) return;
                            } catch (RuntimeException | AssertionError failure) {
                                if (refusedFor == 0) throw failure;
                            }
                        }
                        if (waits == %d || refusedFor > %d) {
                            throw new AssertionError("The site takes no login for now: it answers 429, too many requests, and asks to wait "
                                    + refusedFor + " s. Run fewer tests at once, or run them later.");
                        }
                        System.out.println("The site takes no login for now (429, too many requests): waiting " + refusedFor + " s, then logging in again.");
                        page.waitForTimeout((refusedFor + 1) * 1000);
                        page.navigate(SITE_URL);
                    }
                }
            """;

    private JUnitTestWriter() {}

    /**
     * The test class: a browser opened once for the class, then one test per step, in order — opening the site
     * (step 1), the login when there is one (step 2), then the plan's steps — each named after its step. A step that
     * fails leaves a screenshot of the page in {@value TestEnvironment#REPORT_DIR}, when the run gives one, and the
     * steps after it are not run; in {@value TestEnvironment#EVIDENCE_DIR}, when JTests runs it, the trace of its steps
     * after the login and what the browser told: its address and title then, console errors, requests refused. The
     * site is where {@value TestEnvironment#SITE_URL} says, else at the address the test was made with; each navigate
     * to one of its pages is that page's path on the site's origin.
     */
    public static String write(TestPlan test) {
        List<TestStep> steps = new ArrayList<>();
        List<String> opening = new ArrayList<>();
        opening.add("page.navigate(SITE_URL);");
        steps.add(new TestStep(TestPlan.OPEN_STEP, "Open " + test.url(), opening));
        List<String> login = new ArrayList<>();
        if (test.loginByHand()) {
            login.add("// with the browser shown, Playwright's Inspector waits for the login by hand");
            login.add("Assumptions.assumeTrue(" + literal("false") + ".equals(System.getenv(" + literal(TestEnvironment.HEADLESS)
                    + ")), " + literal("logs in by hand: run it with " + TestEnvironment.HEADLESS + "=false") + ");");
            login.add("page.pause();");
        } else if (!test.loginSteps().isEmpty()) {
            login.add("// with " + TestEnvironment.USERNAME + " and " + TestEnvironment.PASSWORD + " from the environment, then until it is done");
            login.add("logIn(() -> {");
            for (BrowserStep step : test.loginSteps()) login.add("    " + statement(step, test.origin()));
            // a page whose scripts draw its login form shows none for a moment, a refused login's included: the form
            // must stay gone, as the browser's login waited for it
            login.add("    page.waitForTimeout(" + LOGIN_GONE_FOR_MS + ");");
            login.add("    assertThat(page.locator(" + literal(PASSWORD_FIELD) + ")).hasCount(0);");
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
        source.append("// JUnit 5 and Playwright for Java (com.microsoft.playwright:playwright), one test per step. Its environment:\n");
        source.append("//   ").append(TestEnvironment.SITE_URL).append("=<address>   the site's address, when it is not ")
                .append(comment(test.url().toString())).append(": its pages keep their paths\n");
        if (!test.loginSteps().isEmpty()) {
            source.append("//   ").append(TestEnvironment.USERNAME).append(", ").append(TestEnvironment.PASSWORD).append("   the login of ")
                    .append(comment(test.url().getScheme() + "://" + test.url().getRawAuthority())).append('\n');
        }
        source.append("//   ").append(TestEnvironment.HEADLESS).append("=false   to watch it; ").append(TestEnvironment.SLOW_MO).append("=" + TestEnvironment.WATCHED_SLOW_MO + " to watch it slowly\n");
        source.append("//   ").append(TestEnvironment.CHANNEL).append("=chrome|msedge   this computer's browser rather than Playwright's Chromium\n");
        source.append("//   ").append(TestEnvironment.REPORT_DIR).append("=<folder>   where a failed step leaves a screenshot of the page\n");
        source.append("//   ").append(TestEnvironment.EVIDENCE_DIR).append("=<folder>   where it leaves its trace and what the browser told:\n");
        source.append("//       they hold what the site showed, its cookies included; JTests scrubs the login when it runs the test,\n");
        source.append("//       nothing does elsewhere\n");
        source.append("""
                import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

                import java.io.IOException;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.util.ArrayList;
                import java.util.List;

                import com.microsoft.playwright.Browser;
                import com.microsoft.playwright.BrowserContext;
                import com.microsoft.playwright.BrowserType;
                import com.microsoft.playwright.Page;
                import com.microsoft.playwright.Playwright;
                import com.microsoft.playwright.Tracing;
                import com.microsoft.playwright.options.AriaRole;
                import org.junit.jupiter.api.AfterAll;
                import org.junit.jupiter.api.Assumptions;
                import org.junit.jupiter.api.BeforeAll;
                import org.junit.jupiter.api.DisplayName;
                import org.junit.jupiter.api.MethodOrderer;
                import org.junit.jupiter.api.Order;
                import org.junit.jupiter.api.Test;
                import org.junit.jupiter.api.TestInstance;
                import org.junit.jupiter.api.TestMethodOrder;
                import org.opentest4j.TestAbortedException;

                """);
        source.append("@DisplayName(").append(literal(test.request().isBlank() ? test.className() : OneLine.of(test.request()))).append(")\n");
        source.append("@TestInstance(TestInstance.Lifecycle.PER_CLASS)\n");
        source.append("@TestMethodOrder(MethodOrderer.OrderAnnotation.class)\n");
        source.append("class ").append(test.className()).append(" {\n\n");
        source.append("    /** The site's address: ").append(TestEnvironment.SITE_URL).append(" when it is set, else the address the test was made with. */\n");
        source.append("    static final String SITE_URL = siteUrl(").append(literal(test.url().toString())).append(");\n");
        if (steps.stream().anyMatch(step -> step.lines().stream().anyMatch(line -> line.contains(RUN_NUMBER)))) {
            source.append("    /** A number drawn at each run: what the test creates has a name the site does not hold yet. */\n");
            source.append("    static final String ").append(RUN_NUMBER).append(" = String.valueOf(java.util.concurrent.ThreadLocalRandom.current().nextInt(")
                    .append(RunNumber.FROM).append(", ").append(RunNumber.BELOW).append("));\n");
        }
        source.append("    /** The first step its trace records: the login's typing is never in it. */\n");
        source.append("    static final int TRACED_FROM = ").append(test.hasLogin() ? TestPlan.LOGIN_STEP + 1 : TestPlan.OPEN_STEP).append(";\n");
        source.append("    /** What the browser told that a failure keeps: the last lines. */\n");
        source.append("    static final int TOLD_LINES = ").append(TOLD_LINES).append(";\n\n");
        boolean logsIn = !test.loginByHand() && !test.loginSteps().isEmpty();
        source.append("""
                    Playwright playwright;
                    Browser browser;
                    BrowserContext context;
                    Page page;
                    /** The step that did not pass: the steps after it are not run. */
                    int stoppedAt;
                    /** The step under way: what the browser tells is told of it. */
                    int running;
                    /** Whether the trace is recording. */
                    boolean tracing;
%s                    /** What the browser told, each line its step, its kind and its text. */
                    final List<String> told = new ArrayList<>();

                    @BeforeAll
                    void openTheBrowser() {
                        String slowMo = System.getenv("%s");
                        playwright = Playwright.create();
                        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions()
                                .setHeadless(!"false".equals(System.getenv("%s")))
                                .setSlowMo(slowMo == null || slowMo.isBlank() ? 0 : Double.parseDouble(slowMo))
                                .setChannel(System.getenv("%s"));
                        // a trace being recorded is written in the evidence folder, never the system's temporary one:
                        // JTests scrubs that folder, then deletes it, even after a run it killed
                        String evidence = System.getenv("%s");
                        if (evidence != null && !evidence.isBlank()) options.setTracesDir(Path.of(evidence, "%s"));
                        browser = playwright.chromium().launch(options);
                        context = browser.newContext();
                        context.onConsoleMessage(message -> {
                            if ("error".equals(message.type()) || "warning".equals(message.type())) told("console." + message.type(), message.text());
                        });
                        context.onWebError(error -> told("page.error", error.error()));
                        context.onRequestFailed(request -> told("request.failed", request.method() + " " + request.url() + " " + request.failure()));
                        context.onResponse(response -> {
                            if (response.status() >= 400) told("response." + response.status(), response.request().method() + " " + response.url());
                        });
                        page = context.newPage();
                """.formatted(logsIn ? """
                    /** The seconds the site asked to wait when it answered 429, too many requests; 0 while it has not. */
                    int refusedFor;
                    /** Whether the page itself was that answer: it shows no login form, yet nobody is logged in. */
                    boolean pageRefused;
                """ : "", TestEnvironment.SLOW_MO, TestEnvironment.HEADLESS, TestEnvironment.CHANNEL,
                TestEnvironment.EVIDENCE_DIR, TestEnvironment.TRACES_IN_PROGRESS));
        if (logsIn) source.append("        page.onResponse(this::heedTooManyRequests);\n");
        source.append("""
                    }

                    @AfterAll
                    void closeBrowser() {
                        playwright.close();
                    }
                """);
        for (TestStep step : steps) {
            source.append('\n');
            source.append("    @Test\n");
            source.append("    @Order(").append(step.number()).append(")\n");
            source.append("    @DisplayName(").append(literal(step.number() + ". " + OneLine.of(step.caption()))).append(")\n");
            source.append("    void ").append(methodName(step.number())).append("() {\n");
            source.append(BODY).append("step(").append(step.number()).append(", () -> {\n");
            for (String line : step.lines()) source.append(BODY).append("    ").append(line).append('\n');
            source.append(BODY).append("});\n");
            source.append("    }\n");
        }
        source.append("""

                    /**
                     * Runs a step, unless one before it did not pass; a failure leaves a screenshot of the page, its trace
                     * and what the browser told, when asked for.
                     */
                    void step(int number, Runnable body) {
                        Assumptions.assumeTrue(stoppedAt == 0, "Not run: step " + stoppedAt + " did not pass.");
                        running = number;
                        String evidence = System.getenv("%s");
                        boolean kept = evidence != null && !evidence.isBlank();
                        if (kept && !tracing && number >= TRACED_FROM) {
                            try {
                                context.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
                                tracing = true;
                            } catch (RuntimeException noTrace) {
                                // the trace is an aid: the step runs without it
                            }
                        }
                        try {
                            body.run();
                        } catch (TestAbortedException skipped) {
                            stoppedAt = number;
                            throw skipped;
                        } catch (RuntimeException | Error failure) {
                            stoppedAt = number;
                            String reports = System.getenv("%s");
                            if (reports != null && !reports.isBlank()) {
                                try {
                                    page.screenshot(new Page.ScreenshotOptions()
                                            .setPath(Path.of(reports, getClass().getSimpleName() + "%s" + number + "%s")));
                                } catch (RuntimeException noScreenshot) {
                                    // the page is gone with the failure: the report goes without its picture
                                }
                            }
                            if (kept) leaveEvidence(Path.of(evidence), number);
                            throw failure;
                        }
                    }

                    /** The trace up to the failed step, and what the browser told: its address and title then first. */
                    void leaveEvidence(Path folder, int number) {
                        String name = getClass().getSimpleName();
                        try {
                            Files.createDirectories(folder);
                        } catch (IOException unmade) {
                            return;
                        }
                        if (tracing) {
                            tracing = false;
                            try {
                                context.tracing().stop(new Tracing.StopOptions().setPath(folder.resolve(name + "%s")));
                            } catch (RuntimeException noTrace) {
                                // the browser is gone with the failure: the report goes without its trace
                            }
                        }
                        List<String> lines = new ArrayList<>();
                        try {
                            lines.add(number + "\\tpage.url\\t" + oneLine(page.url()));
                            lines.add(number + "\\tpage.title\\t" + oneLine(page.title()));
                        } catch (RuntimeException gone) {
                            // the page is gone: what the browser told before stays
                        }
                        lines.addAll(told);
                        try {
                            Files.write(folder.resolve(name + "%s"), lines);
                        } catch (IOException unwritten) {
                            // the report goes without what the browser told
                        }
                    }

                    void told(String kind, String text) {
                        if (told.size() >= TOLD_LINES) told.remove(0);
                        told.add(running + "\\t" + kind + "\\t" + oneLine(text));
                    }

                    /**
                     * A text on one line, whole — JTests shortens it once the login is scrubbed from it —: a backslash
                     * doubled, a line break said as a backslash and n.
                     */
                    static String oneLine(String text) {
                        return String.valueOf(text).replace("\\\\", "\\\\\\\\").replace("\\r", "").replace("\\n", "\\\\n").replace('\\t', ' ');
                    }

                    /** %s when it is set, else {@code madeWith}: the address the test was made with. */
                    static String siteUrl(String madeWith) {
                        String given = System.getenv("%s");
                        return given == null || given.isBlank() ? madeWith : given.strip();
                    }
                """.formatted(TestEnvironment.EVIDENCE_DIR, TestEnvironment.REPORT_DIR, TestEnvironment.SCREENSHOT_OF_STEP, TestEnvironment.SCREENSHOT,
                TestEnvironment.TRACE, TestEnvironment.BROWSER_LOG, TestEnvironment.SITE_URL, TestEnvironment.SITE_URL));
        if (logsIn) source.append(LOG_IN.formatted(LOGIN_WAIT_SECONDS, MOST_LOGIN_WAITS, LONGEST_LOGIN_WAIT_SECONDS));
        if (steps.stream().anyMatch(step -> step.lines().stream().anyMatch(line -> line.startsWith(TO_A_PAGE_OF_THE_SITE)))) {
            source.append(onTheSite(test));
        }
        source.append("}\n");
        return source.toString();
    }

    /**
     * The generated class's {@code onTheSite}: a page's path on the origin of the site's address. Where the test was
     * made, the site may have answered on another origin than its address's — redirected to https, or to its www. —:
     * while the address is there, the pages are on the origin it answered on, so that the test goes where it went.
     */
    private static String onTheSite(TestPlan test) {
        StringBuilder method = new StringBuilder("""

                    /** A page of the site: its path, on the origin of the site's address — the same page, wherever the site is. */
                    static String onTheSite(String path) {
                        java.net.URI site = java.net.URI.create(SITE_URL);
                """);
        URI madeAt = WebAddress.originOf(test.url());
        if (madeAt.equals(test.origin())) {
            method.append("        return site.getScheme() + \"://\" + site.getRawAuthority() + path;\n");
        } else {
            method.append("        String origin = site.getScheme() + \"://\" + site.getRawAuthority();\n");
            method.append("        // where the test was made, the site answered on another origin, once redirected: its pages are there\n");
            method.append("        return (origin.equals(").append(literal(madeAt.toString())).append(") ? ").append(literal(test.origin().toString()))
                    .append(" : origin) + path;\n");
        }
        return method.append("    }\n").toString();
    }

    /** The name of a step's test method: {@code step01}, {@code step12} — the plan's step a result belongs to. */
    public static String methodName(int stepNumber) {
        return String.format(Locale.ROOT, "step%02d", stepNumber);
    }

    /** The plan's step a test method stands for: its number, or 0 for a method that is not a step's. */
    public static int stepNumber(String methodName) {
        Matcher step = STEP_METHOD.matcher(methodName == null ? "" : methodName);
        return step.matches() ? Integer.parseInt(step.group(1)) : 0;
    }

    /** A step of the test class: its number, its caption, its statements. */
    private record TestStep(int number, String caption, List<String> lines) {}

    /**
     * One step as one statement, a navigate on the site's {@code origin} written as its path on the site's origin
     * wherever the site is ({@code onTheSite}); a navigate elsewhere, or with no origin given, as it is.
     */
    static String statement(BrowserStep step, URI origin) {
        String path = step.action() == StepAction.NAVIGATE ? WebAddress.pathOn(step.value(), origin) : null;
        return path == null ? statement(step) : TO_A_PAGE_OF_THE_SITE + valueExpression(path) + "));";
    }

    /** One step as one statement, a navigate to its address as it is. */
    static String statement(BrowserStep step) {
        return switch (step.action()) {
            case NAVIGATE -> "page.navigate(" + valueExpression(step.value()) + ");";
            case CLICK -> locator(step.target()) + ".click();";
            case FILL -> locator(step.target()) + ".fill(" + valueExpression(step.value()) + ");";
            case SELECT -> locator(step.target()) + ".selectOption(" + valueExpression(step.value()) + ");";
            case TICK -> locator(step.target()) + ".check();";
            case UNTICK -> locator(step.target()) + ".uncheck();";
            case PRESS -> locator(step.target()) + ".press(" + literal(step.value()) + ");";
            case HOVER -> locator(step.target()) + ".hover();";
            case EXPECT_VISIBLE -> "assertThat(" + locator(step.target()) + ").isVisible();";
            case EXPECT_TEXT -> "assertThat(" + locator(step.target()) + ").containsText(" + valueExpression(step.value()) + ");";
            case EXPECT_VALUE -> "assertThat(" + locator(step.target()) + ").hasValue(" + valueExpression(step.value()) + ");";
            case EXPECT_SELECTED -> "assertThat(" + locator(step.target()) + ".locator(\"option:checked\").first()).hasText(" + valueExpression(step.value()) + ");";
            case EXPECT_TITLE -> "assertThat(page).hasTitle(" + valueExpression(step.value()) + ");";
            case EXPECT_TICKED -> "assertThat(" + locator(step.target()) + ").isChecked();";
            case EXPECT_UNTICKED -> "assertThat(" + locator(step.target()) + ").not().isChecked();";
        };
    }

    /** The target as Playwright finds it, exact names, the first match: what PlaywrightBrowser does too. */
    static String locator(Target target) {
        String text = valueExpression(target.text());
        String found = switch (target.kind()) {
            case ROLE -> "page.getByRole(AriaRole." + target.role().toUpperCase(Locale.ROOT)
                    + ", new Page.GetByRoleOptions().setName(" + text + ").setExact(true))";
            case LABEL -> "page.getByLabel(" + text + ", new Page.GetByLabelOptions().setExact(true))";
            case TEXT -> "page.getByText(" + text + ", new Page.GetByTextOptions().setExact(true))";
            case PLACEHOLDER -> "page.getByPlaceholder(" + text + ", new Page.GetByPlaceholderOptions().setExact(true))";
            case TEST_ID -> "page.getByTestId(" + text + ")";
            case CSS -> "page.locator(" + text + ")";
        };
        return found + ".first()";
    }

    /** A value as a Java expression: literals joined with the environment's login and password, and the run's number, where its placeholders are. */
    static String valueExpression(String value) {
        List<String> parts = new ArrayList<>();
        Matcher placeholder = PLACEHOLDER.matcher(value);
        int from = 0;
        while (placeholder.find()) {
            if (placeholder.start() > from) parts.add(literal(value.substring(from, placeholder.start())));
            parts.add(placeholder.group().equals(BrowserStep.RUN) ? RUN_NUMBER
                    : placeholder.group().equals(BrowserStep.USERNAME) ? "System.getenv(" + literal(TestEnvironment.USERNAME) + ")"
                    : "System.getenv(" + literal(TestEnvironment.PASSWORD) + ")");
            from = placeholder.end();
        }
        if (from < value.length() || parts.isEmpty()) parts.add(literal(value.substring(from)));
        return String.join(" + ", parts);
    }

    /**
     * A Java string literal of any text. Backslashes are doubled, so no {@code \}{@code u} escape — which javac reads
     * before anything else — can end the literal; other control characters are octal escapes.
     */
    static String literal(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c == 0x7f) out.append(String.format("\\%03o", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    /** A text on one line of a {@code //} comment: line breaks as spaces, backslashes doubled for javac's unicode escapes. */
    static String comment(String text) {
        return OneLine.of(text.replace("\\", "\\\\"));
    }
}
