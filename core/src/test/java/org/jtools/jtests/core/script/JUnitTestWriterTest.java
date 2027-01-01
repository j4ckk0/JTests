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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

class JUnitTestWriterTest {

    @Test
    void refusesAsATestsNameEveryClassAGeneratedTestOrSuiteImports() {
        String test = JUnitTestWriter.write(TestPlan.ofActions("Orders", "Open the orders", URI.create("https://app.example/"),
                List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type it")), false, null,
                List.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"))));
        String suite = SuiteWriter.write("Everything", "Everything", List.of("Orders"));
        java.util.regex.Matcher imported = java.util.regex.Pattern.compile("(?m)^import (?:static )?[\\w.]+\\.([A-Z]\\w*)(?:\\.\\w+)?;").matcher(test + suite);
        int found = 0;
        while (imported.find()) {
            found++;
            assertTrue(JavaNames.TAKEN.contains(imported.group(1)), imported.group(1) + " is imported: a test of that name would not compile");
        }
        assertTrue(found > 10, "the imports were read");
        // and what the generated code names from java.lang
        for (String used : List.of("Runnable", "RuntimeException", "Error", "Double", "System", "String")) {
            assertTrue(JavaNames.TAKEN.contains(used), used);
        }
    }

    @Test
    void drawsANumberOnlyForATestThatUsesOne() {
        BrowserStep named = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Test-{{run}}", "Type the name.");
        BrowserStep plain = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Test", "Type the name.");
        URI site = URI.create("https://app.example/");
        for (BrowserStep step : List.of(named, plain)) {
            TestPlan plan = new TestPlan("AddOne", "Add one", site, site, List.of(), false, null, List.of(PlanStep.of(step)));
            assertEquals(step == named, JUnitTestWriter.write(plan).contains("static final String RUN_NUMBER = "));
            assertEquals(step == named, PlaywrightSpecWriter.write(plan).contains("const RUN_NUMBER = String("));
        }
    }

    @Test
    void writesEachStepAsOneStatement() {
        assertEquals("page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(\"Save\").setExact(true)).first().click();",
                JUnitTestWriter.statement(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "")));
        assertEquals("page.getByLabel(\"Email\", new Page.GetByLabelOptions().setExact(true)).first().fill(\"me+\" + System.getenv(\"JTESTS_USERNAME\"));",
                JUnitTestWriter.statement(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Email"), "me+{{username}}", "")));
        assertEquals("assertThat(page.getByRole(AriaRole.STATUS, new Page.GetByRoleOptions().setName(\"Saved\").setExact(true)).first()).containsText(\"Tea\");",
                JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_TEXT, Target.role("status", "Saved"), "Tea", "")));
        assertEquals("page.getByLabel(\"Name\", new Page.GetByLabelOptions().setExact(true)).first().fill(\"Test-\" + RUN_NUMBER);",
                JUnitTestWriter.statement(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Test-{{run}}", "")));
        Target size = Target.of(Target.Kind.TEST_ID, "size");
        assertEquals("assertThat(page).hasTitle(\"The guide\");", JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_TITLE, null, "The guide", "")));
        assertEquals("assertThat(page.getByTestId(\"size\").first()).hasValue(\"L\");", JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_VALUE, size, "L", "")));
        assertEquals("assertThat(page.getByTestId(\"size\").first().locator(\"option:checked\").first()).hasText(\"L\");",
                JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_SELECTED, size, "L", "")));
        assertEquals("assertThat(page.getByTestId(\"size\").first()).isChecked();", JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_TICKED, size, null, "")));
        assertEquals("assertThat(page.getByTestId(\"size\").first()).not().isChecked();", JUnitTestWriter.statement(new BrowserStep(StepAction.EXPECT_UNTICKED, size, null, "")));
    }

    @Test
    void quotesEveryTextSoThatNoneEndsItsLiteralOrComment() {
        assertEquals("\"a\\\"b\\\\u0022c\\n\\001\"", JUnitTestWriter.literal("a\"b\\u0022c\n\u0001"));
        assertEquals("two lines \\\\u000a", JUnitTestWriter.comment("two\nlines \\u000a"));
    }

    @Test
    void findsAnElementNamedAfterTheUserByTheUsersName() {
        assertEquals("page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(\"Profile of \" + System.getenv(\"JTESTS_USERNAME\")).setExact(true)).first()",
                JUnitTestWriter.locator(Target.role("link", "Profile of {{username}}")));
    }

    @Test
    void writesAJUnitTestThatLogsInFromTheEnvironmentAndWaitsForIt() {
        String source = JUnitTestWriter.write(TestPlan.ofActions("SaveAnOrder", "Save an order\n*/ evil();",
                URI.create("https://app.example/"),
                List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "")), false, null,
                List.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"))));
        assertTrue(source.contains("class SaveAnOrder {"));
        assertTrue(source.contains("@DisplayName(\"Save an order */ evil();\")"));
        assertTrue(source.contains("@TestMethodOrder(MethodOrderer.OrderAnnotation.class)"), "the steps run in order");
        assertTrue(source.contains("    @Order(1)\n    @DisplayName(\"1. Open https://app.example/\")\n    void step01() {"), "opening the site is step 1: " + source);
        assertTrue(source.contains("    @Test\n    @Order(2)\n    @DisplayName(\"2. Log in\")\n    void step02() {"), "the login is step 2: " + source);
        assertTrue(source.contains("    @Order(3)\n    @DisplayName(\"3. Open the orders\")\n    void step03() {"), "the request's steps follow it");
        assertTrue(source.contains("Assumptions.assumeTrue(stoppedAt == 0"), "a step after one that did not pass is not run");
        assertTrue(source.contains("System.getenv(\"JTESTS_REPORT_DIR\")"), "a failure leaves a screenshot where the run asks");
        assertTrue(source.contains("System.getenv(\"JTESTS_EVIDENCE_DIR\")"), "and its trace and browser log where JTests asks");
        assertTrue(source.contains("static final int TRACED_FROM = 3;"), "the trace begins after the login: its typing is never in it");
        assertTrue(source.contains("context.onConsoleMessage(") && source.contains("context.onResponse("), "what the browser tells is kept");
        assertTrue(source.contains("assertThat(page.locator(\"input[type=password]:visible\")).hasCount(0);"), "the login is waited for");
        assertTrue(source.contains("logIn(() -> {") && source.contains("page.onResponse(this::heedTooManyRequests);"), "a site that limits logins is waited for");
        assertTrue(source.contains("// A test written by JTests: Save an order */ evil();\n"), "the request stays on its comment line");
        assertFalse(source.contains("page.pause()"));
    }

    @Test
    void goesToTheSiteWhereTheEnvironmentSaysAndToItsPagesByTheirPaths() {
        BrowserStep user = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type it");
        BrowserStep start = new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/home?tab=1", "Go where the test starts.");
        String source = JUnitTestWriter.write(TestPlan.ofActions("Orders", "Open the orders", URI.create("https://app.example/shop/"),
                List.of(user), false, start, List.of(
                        new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/orders?status=open#top", "Open the orders"),
                        new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/users/{{username}}", "Open my page"),
                        new BrowserStep(StepAction.NAVIGATE, null, "https://app.example:8443/x", "Another port"),
                        new BrowserStep(StepAction.NAVIGATE, null, "https://elsewhere.example/x", "Leave"))));
        assertTrue(source.contains("//   JTESTS_SITE_URL=<address>   the site's address, when it is not https://app.example/shop/"), source);
        assertTrue(source.contains("    static final String SITE_URL = siteUrl(\"https://app.example/shop/\");\n"), source);
        assertTrue(source.contains("String given = System.getenv(\"JTESTS_SITE_URL\");"), "the address read from the environment");
        assertTrue(source.contains("    @DisplayName(\"1. Open https://app.example/shop/\")\n    void step01() {\n        step(1, () -> {\n"
                + "            page.navigate(SITE_URL);\n"), "step 1 opens the site where it is, named as it was: " + source);
        assertTrue(source.contains("            // Go where the test starts.\n            page.navigate(onTheSite(\"/home?tab=1\"));\n"), source);
        assertTrue(source.contains("page.navigate(onTheSite(\"/orders?status=open#top\"));"), "a page of the site: its path, query and fragment");
        assertTrue(source.contains("page.navigate(onTheSite(\"/users/\" + System.getenv(\"JTESTS_USERNAME\")));"), "its placeholders read as ever");
        assertTrue(source.contains("page.navigate(\"https://app.example:8443/x\");"), "another port is another origin: " + source);
        assertTrue(source.contains("page.navigate(\"https://elsewhere.example/x\");"), "another site's address as it is");
        assertTrue(source.contains("        return site.getScheme() + \"://\" + site.getRawAuthority() + path;\n"), source);
        assertFalse(source.contains("origin.equals("), "the site answered on its address's own origin");

        String clicks = JUnitTestWriter.write(TestPlan.ofActions("Clicks", "", URI.create("https://app.example/"), List.of(), false, null,
                List.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"))));
        assertTrue(clicks.contains("page.navigate(SITE_URL);"));
        assertFalse(clicks.contains("onTheSite"), "no helper a test does not use");
        assertTrue(clicks.contains("static final int TRACED_FROM = 1;"), "no login: the trace begins with the site opened");
    }

    @Test
    void goesWhereTheSiteAnsweredWhileItIsWhereTheTestWasMade() {
        // made at http://app.example, the site answered on https://www.app.example: unset, the test goes where it went
        String source = JUnitTestWriter.write(new TestPlan("Orders", "", URI.create("http://app.example/"), URI.create("https://www.app.example"),
                List.of(), false, null, List.of(PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, "https://www.app.example/orders", "Open the orders")))));
        assertTrue(source.contains("page.navigate(onTheSite(\"/orders\"));"), source);
        assertTrue(source.contains("        return (origin.equals(\"http://app.example\") ? \"https://www.app.example\" : origin) + path;\n"), source);
    }

    @Test
    void skipsALoginByHandWithoutAWindow() {
        String source = JUnitTestWriter.write(TestPlan.ofActions("ByHand", "", URI.create("https://app.example/"),
                List.of(), true, null, List.of()));
        assertTrue(source.contains("Assumptions.assumeTrue(\"false\".equals(System.getenv(\"JTESTS_HEADLESS\"))"));
        assertTrue(source.contains("page.pause();"));
    }

    @Test
    void writesASuiteOfItsTestsInOrder() {
        String suite = SuiteWriter.write("Smoke", "The smoke tests", List.of("Login", "OrderTea"));
        assertTrue(suite.contains("@SelectClasses({Login.class, OrderTea.class})\nclass Smoke {"), suite);
    }

    @Test
    void namesTestsAsJavaClassesOnly() {
        assertNull(JavaNames.refusal("OrderTea2"));
        assertNotNull(JavaNames.refusal("../Evil"));
        assertNotNull(JavaNames.refusal("order"));
        assertNotNull(JavaNames.refusal("Page"));
        assertNotNull(JavaNames.refusal("A".repeat(65)));
        assertEquals("OrderThreeBoxesOfThe", JavaNames.fromWords("Order three boxes of thé!"));
        assertEquals("Test3Boxes", JavaNames.fromWords("3 boxes"));
        assertEquals("PageTest", JavaNames.fromWords("page"));
    }
}
