package org.jtools.jtests.core.plan;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.net.URI;
import java.util.List;

import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.Test;

/** A plan moved onto the site where it is now: its address, its origin, its navigates at their paths. */
class TestPlanTest {

    private static BrowserStep navigate(String url) {
        return new BrowserStep(StepAction.NAVIGATE, null, url, "Go to " + url);
    }

    private static final BrowserStep TYPE_USER = new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, "#user"), BrowserStep.USERNAME, "Type it");
    private static final BrowserStep ORDERS_SHOWN = new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, "Orders"), null, "Shown");

    private static TestPlan madeOnStaging() {
        return new TestPlan("Orders", "Open the orders", URI.create("https://staging.example.com/shop/"), null, List.of(TYPE_USER), false,
                navigate("https://staging.example.com/home?tab=1"), List.of(
                        new PlanStep(navigate("https://staging.example.com/orders?status=open#top"), ORDERS_SHOWN),
                        PlanStep.of(navigate("https://staging.example.com")),
                        PlanStep.of(navigate("https://elsewhere.example/x"))));
    }

    @Test
    void movesItsAddressOriginAndNavigatesOntoTheSitesAddressKeepingTheirPaths() {
        TestPlan moved = madeOnStaging().rebasedOn(URI.create("https://test.example.com/shop/"));
        assertEquals(URI.create("https://test.example.com/shop/"), moved.url());
        assertEquals(URI.create("https://test.example.com"), moved.origin());
        assertEquals("https://test.example.com/home?tab=1", moved.start().value());
        assertEquals("Go to https://staging.example.com/home?tab=1", moved.start().caption(), "a step says what it said");
        assertEquals(List.of("https://test.example.com/orders?status=open#top", "https://test.example.com", "https://elsewhere.example/x"),
                moved.steps().stream().map(step -> step.action().value()).toList(), "its pages at their paths; another site's as it was");
        assertEquals(ORDERS_SHOWN, moved.steps().getFirst().expected());
        assertEquals(List.of(TYPE_USER), moved.loginSteps());
        assertEquals(madeOnStaging().className(), moved.className());
        assertEquals(madeOnStaging().request(), moved.request());
    }

    @Test
    void staysAsItIsWhileTheSiteIsWhereItWasMade() {
        TestPlan plan = madeOnStaging();
        assertSame(plan, plan.rebasedOn(URI.create("https://staging.example.com/shop/")));
        assertSame(plan, plan.rebasedOn(null));
        assertSame(plan, plan.answeredOn(plan.origin()));
    }

    @Test
    void keepsTheOriginTheSiteAnsweredOnWhileItsAddressStaysOnTheSameOrigin() {
        // made at http://app.example, answered on https://www.app.example: an address moved to another path is the same site there
        TestPlan redirected = new TestPlan("Orders", "", URI.create("http://app.example/"), URI.create("https://www.app.example"), List.of(), false,
                null, List.of(PlanStep.of(navigate("https://www.app.example/orders"))));
        TestPlan otherPath = redirected.rebasedOn(URI.create("http://app.example/shop"));
        assertEquals(URI.create("https://www.app.example"), otherPath.origin());
        assertEquals("https://www.app.example/orders", otherPath.steps().getFirst().action().value());

        TestPlan elsewhere = redirected.rebasedOn(URI.create("http://test.app.example/"));
        assertEquals(URI.create("http://test.app.example"), elsewhere.origin(), "the new address's own, until the site answers");
        assertEquals("http://test.app.example/orders", elsewhere.steps().getFirst().action().value());
        // the site at its new address answers on its https: the plan follows it there, as a new test's would be
        TestPlan answered = elsewhere.answeredOn(URI.create("https://test.app.example"));
        assertEquals(URI.create("http://test.app.example/"), answered.url());
        assertEquals("https://test.app.example/orders", answered.steps().getFirst().action().value());
    }

    @Test
    void tellsAPathOnAnOriginFromTheTextOfAnAddress() {
        URI origin = URI.create("http://app.example:80");
        assertEquals("/orders?x=1#top", WebAddress.pathOn("http://app.example:80/orders?x=1#top", origin));
        assertEquals("", WebAddress.pathOn("http://app.example:80", origin));
        assertEquals("?x=1", WebAddress.pathOn("http://app.example:80?x=1", origin));
        assertEquals("/users/{{username}}", WebAddress.pathOn("http://app.example:80/users/{{username}}", origin), "a placeholder no URI accepts");
        assertNull(WebAddress.pathOn("http://app.example:8080/orders", origin), "another port");
        assertNull(WebAddress.pathOn("http://app.example:80.evil.example/", origin), "another host");
        assertNull(WebAddress.pathOn("/orders", origin));
    }
}
