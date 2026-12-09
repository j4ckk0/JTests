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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.Target;

/**
 * Writes a guide's plan as a JUnit 5 test class for Playwright for Java: a browser opened for the class, then one test
 * per step — opening the site; the login as the guide did it, its form then checked gone; each step's action and its
 * expected result, the checks as Playwright assertions —, so that a run tells which step did not pass. Written by
 * JTests from validated steps — never by a model — every text quoted as a Java literal. The environment says the
 * login ({@value TestEnvironment#USERNAME}, {@value TestEnvironment#PASSWORD}) and how to run:
 * {@value TestEnvironment#HEADLESS}, {@value TestEnvironment#SLOW_MO}, {@value TestEnvironment#CHANNEL}. Targets are
 * found as the browser module finds them.
 */
public final class PlaywrightTestWriter {

    /** The field whose absence says the login went through: the browser's login and the test's look for the same. */
    public static final String PASSWORD_FIELD = "input[type=password]:visible";
    /** How long the login form must stay gone for the login to count as done: as long as the guide's login waits. */
    public static final long LOGIN_GONE_FOR_MS = 1_500;
    private static final Pattern PLACEHOLDER = Pattern.compile(Pattern.quote(BrowserStep.USERNAME) + "|" + Pattern.quote(BrowserStep.PASSWORD));
    private static final String BODY = "        ";
    private static final Pattern STEP_METHOD = Pattern.compile("step(\\d+)");

    private PlaywrightTestWriter() {}

    /**
     * The test class: a browser opened once for the class, then one test per step, in order — opening the site
     * (step 1), the login when there is one (step 2), then the plan's steps — each named after its step. A step that
     * fails leaves a screenshot of the page in {@value TestEnvironment#REPORT_DIR}, when the run gives one, and the
     * steps after it are not run.
     */
    public static String write(TestPlan test) {
        List<TestStep> steps = new ArrayList<>();
        List<String> opening = new ArrayList<>();
        opening.add("page.navigate(" + literal(test.url().toString()) + ");");
        steps.add(new TestStep(TestPlan.OPEN_STEP, "Open " + test.url(), opening));
        List<String> login = new ArrayList<>();
        if (test.loginByHand()) {
            login.add("// with the browser shown, Playwright's Inspector waits for the login by hand");
            login.add("Assumptions.assumeTrue(" + literal("false") + ".equals(System.getenv(" + literal(TestEnvironment.HEADLESS)
                    + ")), " + literal("logs in by hand: run it with " + TestEnvironment.HEADLESS + "=false") + ");");
            login.add("page.pause();");
        } else if (!test.loginSteps().isEmpty()) {
            login.add("// with " + TestEnvironment.USERNAME + " and " + TestEnvironment.PASSWORD + " from the environment, then until it is done");
            for (BrowserStep step : test.loginSteps()) login.add(statement(step));
            // a page whose scripts draw its login form shows none for a moment, a refused login's included: the form
            // must stay gone, as the guide's login waited for it
            login.add("page.waitForTimeout(" + LOGIN_GONE_FOR_MS + ");");
            login.add("assertThat(page.locator(" + literal(PASSWORD_FIELD) + ")).hasCount(0);");
        }
        List<String> start = new ArrayList<>();
        if (test.start() != null) {
            start.add("// " + comment(test.start().caption()));
            start.add(statement(test.start()));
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
            lines.add(statement(step.action()));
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
        if (!test.loginSteps().isEmpty()) {
            source.append("//   ").append(TestEnvironment.USERNAME).append(", ").append(TestEnvironment.PASSWORD).append("   the login of ")
                    .append(comment(test.url().getScheme() + "://" + test.url().getRawAuthority())).append('\n');
        }
        source.append("//   ").append(TestEnvironment.HEADLESS).append("=false   to watch it; ").append(TestEnvironment.SLOW_MO).append("=" + TestEnvironment.WATCHED_SLOW_MO + " to watch it slowly\n");
        source.append("//   ").append(TestEnvironment.CHANNEL).append("=chrome|msedge   this computer's browser rather than Playwright's Chromium\n");
        source.append("//   ").append(TestEnvironment.REPORT_DIR).append("=<folder>   where a failed step leaves a screenshot of the page\n");
        source.append("""
                import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

                import java.nio.file.Path;

                import com.microsoft.playwright.Browser;
                import com.microsoft.playwright.BrowserContext;
                import com.microsoft.playwright.BrowserType;
                import com.microsoft.playwright.Page;
                import com.microsoft.playwright.Playwright;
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
        source.append("@DisplayName(").append(literal(test.request().isBlank() ? test.className() : oneLine(test.request()))).append(")\n");
        source.append("@TestInstance(TestInstance.Lifecycle.PER_CLASS)\n");
        source.append("@TestMethodOrder(MethodOrderer.OrderAnnotation.class)\n");
        source.append("class ").append(test.className()).append(" {\n\n");
        source.append("""
                    Playwright playwright;
                    Browser browser;
                    BrowserContext context;
                    Page page;
                    /** The step that did not pass: the steps after it are not run. */
                    int stoppedAt;

                    @BeforeAll
                    void openTheBrowser() {
                        String slowMo = System.getenv("%s");
                        playwright = Playwright.create();
                        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                                .setHeadless(!"false".equals(System.getenv("%s")))
                                .setSlowMo(slowMo == null || slowMo.isBlank() ? 0 : Double.parseDouble(slowMo))
                                .setChannel(System.getenv("%s")));
                        context = browser.newContext();
                        page = context.newPage();
                """.formatted(TestEnvironment.SLOW_MO, TestEnvironment.HEADLESS, TestEnvironment.CHANNEL));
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
            source.append("    @DisplayName(").append(literal(step.number() + ". " + oneLine(step.caption()))).append(")\n");
            source.append("    void ").append(methodName(step.number())).append("() {\n");
            source.append(BODY).append("step(").append(step.number()).append(", () -> {\n");
            for (String line : step.lines()) source.append(BODY).append("    ").append(line).append('\n');
            source.append(BODY).append("});\n");
            source.append("    }\n");
        }
        source.append("""

                    /** Runs a step, unless one before it did not pass; a failure leaves a screenshot of the page, when asked for. */
                    void step(int number, Runnable body) {
                        Assumptions.assumeTrue(stoppedAt == 0, "Not run: step " + stoppedAt + " did not pass.");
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
                                            .setPath(Path.of(reports, getClass().getSimpleName() + "-step-" + number + ".png")));
                                } catch (RuntimeException noScreenshot) {
                                    // the page is gone with the failure: the report goes without its picture
                                }
                            }
                            throw failure;
                        }
                    }
                }
                """.formatted(TestEnvironment.REPORT_DIR));
        return source.toString();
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

    /** One step as one statement. */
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

    /** A value as a Java expression: literals joined with the environment's login and password where its placeholders are. */
    static String valueExpression(String value) {
        List<String> parts = new ArrayList<>();
        Matcher placeholder = PLACEHOLDER.matcher(value);
        int from = 0;
        while (placeholder.find()) {
            if (placeholder.start() > from) parts.add(literal(value.substring(from, placeholder.start())));
            parts.add(placeholder.group().equals(BrowserStep.USERNAME) ? "System.getenv(" + literal(TestEnvironment.USERNAME) + ")"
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
        return oneLine(text.replace("\\", "\\\\"));
    }

    private static String oneLine(String text) {
        return text.replaceAll("[\\r\\n\\u2028\\u2029\\u0085]+", " ").strip();
    }
}
