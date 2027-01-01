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

import java.util.Map;
import java.util.Optional;

import org.jtools.framework.support.Json;

/**
 * A line a run's JVM ({@link JUnitChildRunner}) tells {@link JUnitTestExecutor}, among what the tests print: a test
 * started, or finished — its status, how long it took, its failure's message and trace. {@link #PREFIX} then a JSON
 * object; the keys are spelled here only.
 *
 * @param status an outcome's name, as {@code TestOutcome} spells it; null for a test started
 */
record ChildReport(boolean started, String testClass, String testMethod, String displayName, String status, long durationMs,
                   String message, String trace) {

    /** What starts a report, among the lines the tests themselves print. */
    static final String PREFIX = "@@jtests ";

    /** The line that tells it. */
    String line() {
        Map<String, Object> event = Json.obj();
        event.put("event", started ? "started" : "finished");
        event.put("testClass", testClass);
        event.put("testMethod", testMethod);
        event.put("displayName", displayName);
        if (status != null) event.put("status", status);
        event.put("durationMs", durationMs);
        if (message != null) event.put("message", message);
        if (trace != null) event.put("trace", trace);
        return PREFIX + Json.write(event);
    }

    /** Whether the line is a report, not the tests' own output. */
    static boolean isReport(String line) {
        return line.startsWith(PREFIX);
    }

    /** The report a line tells; none when it holds no JSON object. */
    static Optional<ChildReport> read(String line) {
        if (!(Json.parse(line.substring(PREFIX.length())) instanceof Map<?, ?> event)) return Optional.empty();
        return Optional.of(new ChildReport("started".equals(event.get("event")), String.valueOf(event.get("testClass")),
                event.get("testMethod") instanceof String method ? method : "", String.valueOf(event.get("displayName")),
                event.get("status") instanceof String status ? status : null,
                event.get("durationMs") instanceof Number ms ? ms.longValue() : 0,
                (String) event.get("message"), (String) event.get("trace")));
    }
}
