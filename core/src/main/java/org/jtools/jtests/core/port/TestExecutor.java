package org.jtools.jtests.core.port;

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

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compiles saved tests and runs them on the JUnit Platform, in a JVM of their own: the runner module implements it.
 * A run reports each test as it ends, and can be cancelled — the JVM and what it started (Node.js, the browser) with it.
 */
public interface TestExecutor {

    /** How a test ended. */
    enum TestOutcome {
        PASSED, FAILED, ABORTED, SKIPPED;

        public String jsonName() { return name().toLowerCase(Locale.ROOT); }

        /** An outcome as {@link #jsonName()} wrote it; a name it does not know reads as aborted. */
        public static TestOutcome fromJsonName(String name) {
            for (TestOutcome outcome : values()) if (outcome.jsonName().equals(name)) return outcome;
            return ABORTED;
        }
    }

    /**
     * One test's result: its class and method — the method tells a plan's step, {@code step03} —, the name it shows,
     * how it ended, how long it took, and why it failed: the message and the trace, as the test's JVM told them (the
     * caller scrubs them).
     */
    record TestResult(String testClass, String testMethod, String displayName, TestOutcome outcome, long durationMs, String message,
                      String trace) {}

    /** What a run tells as it goes. */
    interface Listener {
        void testStarted(String testClass, String displayName);

        void testFinished(TestResult result);

        /** A line the tests or the browser wrote. */
        void output(String line);
    }

    /** A run under way. */
    interface Execution {
        /** Waits for the end; true when the run ended in time with no test failed — skipped ones do not count. */
        boolean await() throws InterruptedException;

        /** Stops the run: its JVM and every process it started. */
        void cancel();
    }

    /**
     * Compiles these classes of the folder — what they use of it with them — into {@code classes}; refused with
     * javac's own words when they do not compile.
     */
    void compile(Path sources, List<String> classNames, Path classes) throws TestExecutionException;

    /** Starts a run of these classes (tests or suites) of {@code classes}, the environment added to the JVM's. */
    Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) throws TestExecutionException;

    /** Why saved tests cannot be compiled or run: javac's diagnostics, a runtime without a compiler, a JVM that would not start. */
    class TestExecutionException extends Exception {
        public TestExecutionException(String message) { super(message); }
    }
}
