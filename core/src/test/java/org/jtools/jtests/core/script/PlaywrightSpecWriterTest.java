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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** The Playwright Test specs JTests writes in TypeScript: the same test as its JUnit class, step for step. */
class PlaywrightSpecWriterTest {

    @Test
    void writesEachStepAsOneStatement() {
        assertEquals("await page.getByRole('button', { name: 'Save', exact: true }).first().click();",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.CLICK, Target.role("button", "Save"), null, "")));
        assertEquals("await page.getByLabel('Email', { exact: true }).first().fill('me+' + login('JTESTS_USERNAME'));",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Email"), "me+{{username}}", "")));
        assertEquals("await expect(page.getByRole('status', { name: 'Saved', exact: true }).first()).toContainText('Tea');",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_TEXT, Target.role("status", "Saved"), "Tea", "")));
        assertEquals("await page.getByLabel('Name', { exact: true }).first().fill('Test-' + RUN_NUMBER);",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.LABEL, "Name"), "Test-{{run}}", "")));
        Target size = Target.of(Target.Kind.TEST_ID, "size");
        assertEquals("await expect(page).toHaveTitle('The guide');", PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_TITLE, null, "The guide", "")));
        assertEquals("await expect(page.getByTestId('size').first()).toHaveValue('L');", PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_VALUE, size, "L", "")));
        assertEquals("await expect(page.getByTestId('size').first().locator('option:checked').first()).toHaveText('L');",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_SELECTED, size, "L", "")));
        assertEquals("await expect(page.getByTestId('size').first()).toBeChecked();", PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_TICKED, size, null, "")));
        assertEquals("await expect(page.getByTestId('size').first()).not.toBeChecked();", PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_UNTICKED, size, null, "")));
        assertEquals("await expect(page.getByText('Orders', { exact: true }).first()).toBeVisible();",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "")));
        assertEquals("await page.getByTestId('size').first().selectOption('L');",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.SELECT, Target.of(Target.Kind.TEST_ID, "size"), "L", "")));
        assertEquals("await page.getByPlaceholder('Search', { exact: true }).first().press('Enter');",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.PRESS, Target.of(Target.Kind.PLACEHOLDER, "Search"), "Enter", "")));
        assertEquals("await page.locator('#terms').first().check();",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.TICK, Target.of(Target.Kind.CSS, "#terms"), null, "")));
        assertEquals("await page.goto('https://elsewhere.example/');",
                PlaywrightSpecWriter.statement(new BrowserStep(StepAction.NAVIGATE, null, "https://elsewhere.example/", "")));
    }

    @Test
    void quotesEveryTextSoThatNoneEndsItsLiteralOrLine() {
        assertEquals("'a\\'b\"c\\\\u0027\\n\\x01\\u2028\\ud83d\\ude00'", PlaywrightSpecWriter.literal("a'b\"c\\u0027\n\u0001\u2028😀"));
        assertEquals("two lines \\u000a end", PlaywrightSpecWriter.comment("two\nlines \\u000a\u2028end"));
    }

    @Test
    void writesASerialSpecThatLogsInFromTheEnvironmentAndWaitsForIt() {
        String source = PlaywrightSpecWriter.write(TestPlan.ofActions("SaveAnOrder", "Save an order\n'); evil(); ('",
                URI.create("https://app.example/"),
                List.of(new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "")), false, null,
                List.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"))));
        assertTrue(source.contains("import { test, expect, type Page, type Response } from '@playwright/test';"));
        assertTrue(source.contains("await logIn(async () => {") && source.contains("page.on('response', heedTooManyRequests);"), "a site that limits logins is waited for");
        assertTrue(source.contains("test.describe('Save an order \\'); evil(); (\\'', () => {"), source);
        assertTrue(source.contains("test.describe.configure({ mode: 'serial' });"), "the steps run in order, one that fails skipping the rest");
        assertTrue(source.contains("    test('1. Open https://app.example/', async () => {\n        await page.goto(SITE_URL);"), source);
        assertTrue(source.contains("    test('2. Log in', async () => {\n"), "the login is step 2: " + source);
        assertTrue(source.contains("    test('3. Open the orders', async () => {\n"), "the request's steps follow it");
        assertTrue(source.contains("await page.locator('#user').first().fill(login('JTESTS_USERNAME'));"));
        assertTrue(source.contains("await page.waitForTimeout(1500);\n            await expect(page.locator('input[type=password]:visible')).toHaveCount(0);"),
                "the login is waited for");
        assertTrue(source.contains("function login(variable: string): string {"), "the login read from the environment");
        assertTrue(source.contains("const SITE_URL = process.env.JTESTS_SITE_URL?.trim() || 'https://app.example/';"));
        assertTrue(source.contains("testInfo.attach('screenshot'"), "a failure leaves a screenshot in the report");
        assertTrue(source.contains("// A test written by JTests: Save an order '); evil(); ('\n"), "the request stays on its comment line");
        assertFalse(source.contains("page.pause()"));
        assertFalse(source.contains("function onTheSite"), "no page of the site gone to");
    }

    @Test
    void goesToTheSiteWhereTheEnvironmentSaysAndToItsPagesByTheirPaths() {
        BrowserStep start = new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/home?tab=1", "Go where the test starts.");
        String source = PlaywrightSpecWriter.write(TestPlan.ofActions("Orders", "Open the orders", URI.create("https://app.example/shop/"),
                List.of(), false, start, List.of(
                        new BrowserStep(StepAction.NAVIGATE, null, "https://app.example/orders?status=open#top", "Open the orders"),
                        new BrowserStep(StepAction.NAVIGATE, null, "https://app.example:8443/x", "Another port"))));
        assertTrue(source.contains("    test('1. Open https://app.example/shop/', async () => {\n        await page.goto(SITE_URL);\n"
                + "        // Go where the test starts.\n        await page.goto(onTheSite('/home?tab=1'));\n"), "no login: the start is step 1's: " + source);
        assertTrue(source.contains("await page.goto(onTheSite('/orders?status=open#top'));"));
        assertTrue(source.contains("await page.goto('https://app.example:8443/x');"), "another origin is another site");
        assertTrue(source.contains("function onTheSite(path: string): string {\n    const origin = new URL(SITE_URL).origin;\n    return origin + path;\n}"), source);
        assertFalse(source.contains("function login"), "no login read");
    }

    @Test
    void goesWhereTheSiteAnsweredWhileItIsWhereTheTestWasMade() {
        TestPlan redirected = new TestPlan("Orders", "Open the orders", URI.create("http://app.example/"), URI.create("https://www.app.example"),
                List.of(), false, null, List.of(PlanStep.of(new BrowserStep(StepAction.NAVIGATE, null, "https://www.app.example/orders", "Open the orders"))));
        String source = PlaywrightSpecWriter.write(redirected);
        assertTrue(source.contains("return (origin === new URL('http://app.example').origin ? 'https://www.app.example' : origin) + path;"), source);
    }

    @Test
    void skipsALoginByHandWithoutAWindowAndWaitsForItWithOne() {
        String source = PlaywrightSpecWriter.write(TestPlan.ofActions("Orders", "Open the orders", URI.create("https://app.example/"),
                List.of(), true, null, List.of(new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, "Orders"), null, "Open the orders"))));
        assertTrue(source.contains("test.skip(process.env.JTESTS_HEADLESS !== 'false', 'logs in by hand: run it with JTESTS_HEADLESS=false');"), source);
        assertTrue(source.contains("    test('2. Log in by hand', async () => {\n"), source);
        assertTrue(source.contains("test.setTimeout(0);\n        await page.pause();"), "the Inspector waits as long as the login takes");
    }
}
