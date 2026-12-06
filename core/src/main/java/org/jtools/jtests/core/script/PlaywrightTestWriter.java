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

import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.Target;

/**
 * Writes a guide as a JUnit 5 test class for Playwright for Java: a browser for the class, a fresh context and page
 * for the test, the application opened, the login as the guide did it — then checked gone —, and each step with its
 * caption as a comment, the checks as Playwright assertions. Written by JTests from validated steps — never by a
 * model — every text quoted as a Java literal. The environment says the login ({@value #USERNAME_VARIABLE},
 * {@value #PASSWORD_VARIABLE}) and how to run: {@value #HEADLESS_VARIABLE}, {@value #SLOW_MO_VARIABLE},
 * {@value #CHANNEL_VARIABLE}. Targets are found as the browser module finds them.
 */
public final class PlaywrightTestWriter {

    public static final String USERNAME_VARIABLE = "JTESTS_USERNAME";
    public static final String PASSWORD_VARIABLE = "JTESTS_PASSWORD";
    /** {@code false} shows the browser; by default a test runs without a window. */
    public static final String HEADLESS_VARIABLE = "JTESTS_HEADLESS";
    /** Milliseconds between Playwright's actions, to watch a test. */
    public static final String SLOW_MO_VARIABLE = "JTESTS_SLOW_MO";
    /** {@code chrome} or {@code msedge}: this computer's browser instead of Playwright's Chromium. */
    public static final String CHANNEL_VARIABLE = "JTESTS_BROWSER_CHANNEL";
    /** The field whose absence says the login went through: the browser's login and the test's look for the same. */
    public static final String PASSWORD_FIELD = "input[type=password]:visible";
    private static final Pattern PLACEHOLDER = Pattern.compile(Pattern.quote(GuideStep.USERNAME) + "|" + Pattern.quote(GuideStep.PASSWORD));
    private static final String BODY = "        ";

    /**
     * A test to write: its class name ({@link JavaNames}), what it does (the user's request), where it starts, how it
     * logged in (its login steps, or by hand), the page it then went to, and its steps.
     */
    public record GuidedTest(String className, String request, URI url, List<GuideStep> loginSteps, boolean loggedInByHand,
                             GuideStep start, List<GuideStep> steps) {}

    private PlaywrightTestWriter() {}

    public static String write(GuidedTest test) {
        List<String> body = new ArrayList<>();
        boolean needsLogin = !test.loginSteps().isEmpty();
        body.add("page.navigate(" + literal(test.url().toString()) + ");");
        if (test.loggedInByHand()) {
            body.add("// This application is logged in by hand: with the browser shown, Playwright's Inspector waits for it.");
            body.add("Assumptions.assumeTrue(" + literal("false") + ".equals(System.getenv(" + literal(HEADLESS_VARIABLE)
                    + ")), " + literal("logs in by hand: run it with " + HEADLESS_VARIABLE + "=false") + ");");
            body.add("page.pause();");
        } else if (needsLogin) {
            body.add("// Log in, with " + USERNAME_VARIABLE + " and " + PASSWORD_VARIABLE + " from the environment, and wait until it is done.");
            for (GuideStep step : test.loginSteps()) body.add(statement(step));
            body.add("assertThat(page.locator(" + literal(PASSWORD_FIELD) + ")).hasCount(0);");
        }
        if (test.start() != null) {
            body.add("// " + comment(test.start().caption()));
            body.add(statement(test.start()));
        }
        for (int i = 0; i < test.steps().size(); i++) {
            GuideStep step = test.steps().get(i);
            body.add("");
            body.add("// " + (i + 1) + ". " + comment(step.caption()));
            body.add(statement(step));
        }
        StringBuilder source = new StringBuilder();
        source.append("// A test written by JTests").append(test.request().isBlank() ? "" : ": " + comment(test.request())).append('\n');
        source.append("//\n");
        source.append("// JUnit 5 and Playwright for Java (com.microsoft.playwright:playwright). Its environment:\n");
        if (needsLogin) {
            source.append("//   ").append(USERNAME_VARIABLE).append(", ").append(PASSWORD_VARIABLE).append("   the login of ")
                    .append(comment(test.url().getScheme() + "://" + test.url().getRawAuthority())).append('\n');
        }
        source.append("//   ").append(HEADLESS_VARIABLE).append("=false   to watch it; ").append(SLOW_MO_VARIABLE).append("=500 to watch it slowly\n");
        source.append("//   ").append(CHANNEL_VARIABLE).append("=chrome|msedge   this computer's browser rather than Playwright's Chromium\n");
        source.append("""
                import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

                import com.microsoft.playwright.Browser;
                import com.microsoft.playwright.BrowserContext;
                import com.microsoft.playwright.BrowserType;
                import com.microsoft.playwright.Page;
                import com.microsoft.playwright.Playwright;
                import com.microsoft.playwright.options.AriaRole;
                import org.junit.jupiter.api.AfterAll;
                import org.junit.jupiter.api.AfterEach;
                import org.junit.jupiter.api.Assumptions;
                import org.junit.jupiter.api.BeforeAll;
                import org.junit.jupiter.api.BeforeEach;
                import org.junit.jupiter.api.DisplayName;
                import org.junit.jupiter.api.Test;

                """);
        source.append("@DisplayName(").append(literal(test.request().isBlank() ? test.className() : oneLine(test.request()))).append(")\n");
        source.append("class ").append(test.className()).append(" {\n\n");
        source.append("""
                    static Playwright playwright;
                    static Browser browser;
                    BrowserContext context;
                    Page page;

                    @BeforeAll
                    static void launchBrowser() {
                        String slowMo = System.getenv("%s");
                        playwright = Playwright.create();
                        browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                                .setHeadless(!"false".equals(System.getenv("%s")))
                                .setSlowMo(slowMo == null || slowMo.isBlank() ? 0 : Double.parseDouble(slowMo))
                                .setChannel(System.getenv("%s")));
                    }

                    @AfterAll
                    static void closeBrowser() {
                        playwright.close();
                    }

                    @BeforeEach
                    void openPage() {
                        context = browser.newContext();
                        page = context.newPage();
                    }

                    @AfterEach
                    void closePage() {
                        context.close();
                    }

                """.formatted(SLOW_MO_VARIABLE, HEADLESS_VARIABLE, CHANNEL_VARIABLE));
        source.append("    @Test\n");
        source.append("    void ").append(JavaNames.methodName(test.className())).append("() {\n");
        for (String line : body) source.append(line.isEmpty() ? "" : BODY + line).append('\n');
        source.append("    }\n");
        source.append("}\n");
        return source.toString();
    }

    /** Whether a test's source reads the site's login from the environment: a run gives it the login then. */
    public static boolean readsLogin(String source) {
        return source.contains("System.getenv(" + literal(USERNAME_VARIABLE) + ")") || source.contains("System.getenv(" + literal(PASSWORD_VARIABLE) + ")");
    }

    /** One step as one statement. */
    static String statement(GuideStep step) {
        return switch (step.action()) {
            case NAVIGATE -> "page.navigate(" + valueExpression(step.value()) + ");";
            case CLICK -> locator(step.target()) + ".click();";
            case FILL -> locator(step.target()) + ".fill(" + valueExpression(step.value()) + ");";
            case SELECT -> locator(step.target()) + ".selectOption(" + valueExpression(step.value()) + ");";
            case CHECK -> locator(step.target()) + ".check();";
            case UNCHECK -> locator(step.target()) + ".uncheck();";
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
            parts.add(placeholder.group().equals(GuideStep.USERNAME) ? "System.getenv(" + literal(USERNAME_VARIABLE) + ")"
                    : "System.getenv(" + literal(PASSWORD_VARIABLE) + ")");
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
