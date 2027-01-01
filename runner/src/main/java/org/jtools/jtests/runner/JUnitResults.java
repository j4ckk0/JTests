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

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;

/**
 * A JUnit run's results as JTests tells them, the same in a run's own JVM ({@link JUnitChildRunner}) and in a
 * ready-to-run suite ({@link ConsoleRunner}): each test's time, its outcome, its class and method, its trace cut.
 */
final class JUnitResults {

    /** The most of a stack trace kept: its top says where it failed. */
    static final int MAX_TRACE = 6_000;

    private final Map<String, Long> startedAt = new ConcurrentHashMap<>();

    void started(TestIdentifier id) {
        startedAt.put(id.getUniqueId(), System.currentTimeMillis());
    }

    /** How long it ran, in milliseconds: none when its start was not seen. */
    long elapsedMs(TestIdentifier id) {
        long now = System.currentTimeMillis();
        return now - startedAt.getOrDefault(id.getUniqueId(), now);
    }

    /** Whether an end is told: a test's, or a class's whose set-up failed or was aborted — told as a test of its own. */
    static boolean told(TestIdentifier id, TestExecutionResult result) {
        return id.isTest() || result.getStatus() != TestExecutionResult.Status.SUCCESSFUL;
    }

    static TestOutcome outcome(TestExecutionResult result) {
        return switch (result.getStatus()) {
            case SUCCESSFUL -> TestOutcome.PASSED;
            case FAILED -> TestOutcome.FAILED;
            case ABORTED -> TestOutcome.ABORTED;
        };
    }

    /** The test's class: its method's, or its own; {@code otherwise} when it has neither. */
    static String classOf(TestIdentifier id, String otherwise) {
        Object source = id.getSource().orElse(null);
        if (source instanceof MethodSource method) return method.getClassName();
        if (source instanceof ClassSource type) return type.getClassName();
        return otherwise;
    }

    /** The test's method; none for a class. */
    static String methodOf(TestIdentifier id) {
        return id.getSource().orElse(null) instanceof MethodSource method ? method.getMethodName() : "";
    }

    /** The error's stack trace, scrubbed then cut to {@link #MAX_TRACE}. */
    static String trace(Throwable error, UnaryOperator<String> scrub) {
        StringWriter text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        String whole = scrub.apply(text.toString());
        return whole.length() > MAX_TRACE ? whole.substring(0, MAX_TRACE) + "\n…" : whole;
    }
}
