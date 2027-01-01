package org.jtools.jtests.core.build;

/*-
 * #%L
 * JTests browser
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.sun.net.httpserver.HttpServer;

import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A value replaced throughout a test, on a real page: written the way its field takes it, or the test put back as it was. */
class ReplacedValueInBrowserTest {

    private HttpServer server;
    private BuildSession session;

    @BeforeEach
    void aTestThatTypesADateInTwoFields() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = "<!doctype html><title>Trip</title><input id='day' type='date'><input id='note'>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        URI site = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        session = new BuildSession(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), () -> { throw new AssertionError("no model"); });
        TestPlan plan = TestPlan.ofActions("Trip", "Plan a trip", site, List.of(), false, null, List.of(typed("#day", "2027-04-14"), typed("#note", "Leaves 14/04/2027")));
        PlanStep day = new PlanStep(plan.steps().getFirst().action(), new BrowserStep(StepAction.EXPECT_VALUE, Target.of(Target.Kind.CSS, "#day"), "2027-04-14", "Check the day"));
        session.loadTest("trip", new TestPlan(plan.className(), plan.request(), plan.url(), plan.origin(), plan.loginSteps(), plan.loginByHand(), plan.start(),
                List.of(day, plan.steps().getLast())));
    }

    private static BrowserStep typed(String field, String value) {
        return new BrowserStep(StepAction.FILL, Target.of(Target.Kind.CSS, field), value, "Type it");
    }

    @AfterEach
    void stop() {
        session.close();
        server.stop(0);
    }

    private List<String> values() { return session.state().steps().stream().map(step -> step.action().value()).toList(); }

    @Test
    void aDateIsFoundAndWrittenAsEachFieldTakesIt() {
        assertEquals(List.of(0, 1), session.replaceValue("14/04/2027", "21/04/2027", "replace 14/04/2027 with 21/04/2027"));
        BuildState played = session.playToTheEnd(Credentials.none());
        assertEquals(List.of("2027-04-21", "Leaves 21/04/2027"), values(), "a text field takes it as it is said");
        assertEquals("2027-04-21", played.steps().getFirst().expected().value());
        assertTrue(played.failingChecks().isEmpty(), "the field holds it: " + played.failingChecks());
    }

    @Test
    void aDateSaidOtherwiseThanTheFieldsWayIsWrittenItsWayOnThePage() {
        session.replaceValue("2027-04-14", "21/04/2027", "replace 2027-04-14 with 21/04/2027");
        BuildState played = session.playToTheEnd(Credentials.none());
        assertEquals("2027-04-21", values().getFirst());
        assertTrue(played.failingChecks().isEmpty(), "its check follows: " + played.failingChecks());
    }

    @Test
    void aValueTheFieldDoesNotTakeLeavesTheTestAsItWas() {
        session.replaceValue("14/04/2027", "tomorrow", "replace 14/04/2027 with tomorrow");
        JTestsException refused = assertThrows(JTestsException.class, () -> session.playToTheEnd(Credentials.none()));
        assertEquals("The field of step 2 does not take “tomorrow”. The test is as it was before.", refused.getMessage());
        assertEquals(List.of("2027-04-14", "Leaves 14/04/2027"), values());
    }

    @Test
    void aDateThatCanBeTwoIsAsked() {
        session.replaceValue("2027-04-14", "03/04/2027", "replace 2027-04-14 with 03/04/2027");
        JTestsException asked = assertThrows(JTestsException.class, () -> session.playToTheEnd(Credentials.none()));
        assertTrue(asked.getMessage().contains("can be two dates"), asked.getMessage());
        assertEquals("2027-04-14", values().getFirst());
    }
}
