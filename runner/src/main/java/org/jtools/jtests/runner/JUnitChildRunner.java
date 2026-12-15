package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

import org.jtools.framework.support.Json;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/**
 * The main class of a run's own JVM: the classes named on its command line run on the JUnit Platform — a test class
 * by Jupiter, a suite by the suite engine — and each test's start and end are told on standard output as one line
 * {@value #PREFIX} and a JSON object, which {@link JUnitTestExecutor} reads. Exits 1 when a test, or a class's
 * set-up, failed; else 0, skipped and aborted tests included.
 */
public final class JUnitChildRunner {

    /** What starts a line of the run's reports, among what the tests themselves print. */
    static final String PREFIX = "@@jtests ";

    private JUnitChildRunner() {}

    public static void main(String[] classNames) {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request()
                .selectors(Arrays.stream(classNames).map(DiscoverySelectors::selectClass).toList())
                .build();
        Reporter reporter = new Reporter(out);
        Launcher launcher = LauncherFactory.create();
        launcher.execute(request, reporter);
        out.flush();
        System.exit(reporter.failed.get() ? 1 : 0);
    }

    /** Tells each test's start and end; a class whose set-up failed or was aborted is told as a test of its own. */
    private static final class Reporter implements TestExecutionListener {
        private final PrintStream out;
        private final JUnitResults results = new JUnitResults();
        final AtomicBoolean failed = new AtomicBoolean();

        Reporter(PrintStream out) { this.out = out; }

        @Override
        public void executionStarted(TestIdentifier id) {
            results.started(id);
            if (id.isTest()) tell("started", id, null, 0, null);
        }

        @Override
        public void executionSkipped(TestIdentifier id, String reason) {
            if (id.isTest()) tell("finished", id, "SKIPPED", 0, reason);
        }

        @Override
        public void executionFinished(TestIdentifier id, TestExecutionResult result) {
            long duration = results.elapsedMs(id);
            if (!JUnitResults.told(id, result)) return;
            if (result.getStatus() == TestExecutionResult.Status.FAILED) failed.set(true);
            Map<String, Object> event = event("finished", id, JUnitResults.outcome(result).name(), duration, null);
            result.getThrowable().ifPresent(error -> {
                event.put("message", String.valueOf(error.getMessage()));
                event.put("trace", JUnitResults.trace(error, UnaryOperator.identity()));
            });
            out.println(PREFIX + Json.write(event));
        }

        private void tell(String kind, TestIdentifier id, String status, long duration, String message) {
            Map<String, Object> event = event(kind, id, status, duration, message);
            out.println(PREFIX + Json.write(event));
        }

        private static Map<String, Object> event(String kind, TestIdentifier id, String status, long duration, String message) {
            Map<String, Object> event = Json.obj();
            event.put("event", kind);
            event.put("testClass", JUnitResults.classOf(id, ""));
            event.put("testMethod", JUnitResults.methodOf(id));
            event.put("displayName", id.getDisplayName());
            if (status != null) event.put("status", status);
            event.put("durationMs", duration);
            if (message != null) event.put("message", message);
            return event;
        }
    }
}
