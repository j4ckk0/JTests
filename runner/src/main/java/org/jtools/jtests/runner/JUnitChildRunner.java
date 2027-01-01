package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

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
 * by Jupiter, a suite by the suite engine — and each test's start and end are told on standard output, a line each
 * ({@link ChildReport}), which {@link JUnitTestExecutor} reads. Exits 1 when a test, or a class's set-up, failed; else
 * 0, skipped and aborted tests included.
 */
public final class JUnitChildRunner {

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
            if (id.isTest()) tell(true, id, null, 0, null, null);
        }

        @Override
        public void executionSkipped(TestIdentifier id, String reason) {
            if (id.isTest()) tell(false, id, "SKIPPED", 0, reason, null);
        }

        @Override
        public void executionFinished(TestIdentifier id, TestExecutionResult result) {
            long duration = results.elapsedMs(id);
            if (!JUnitResults.told(id, result)) return;
            if (result.getStatus() == TestExecutionResult.Status.FAILED) failed.set(true);
            Throwable error = result.getThrowable().orElse(null);
            tell(false, id, JUnitResults.outcome(result).name(), duration, error == null ? null : String.valueOf(error.getMessage()),
                    error == null ? null : JUnitResults.trace(error, UnaryOperator.identity()));
        }

        private void tell(boolean started, TestIdentifier id, String status, long duration, String message, String trace) {
            out.println(new ChildReport(started, JUnitResults.classOf(id, ""), JUnitResults.methodOf(id), id.getDisplayName(), status,
                    duration, message, trace).line());
        }
    }
}
