package org.jtools.jtests.core.workbench;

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

import java.util.List;
import java.util.Map;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.SaidJson;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.port.TestExecutor.TestResult;

/**
 * A run as the workspace keeps it, {@code runs/<id>.json}: its title, browser, classes, status and times, its counts,
 * each test method's result and the end of its output. The API answers a run in a JSON of its own
 * ({@code WorkbenchApi.run}), with the same keys today: two formats that may part, kept apart on purpose.
 */
final class RunJson {

    private RunJson() {}

    static Map<String, Object> of(RunRecord run) {
        Map<String, Object> json = Json.obj();
        json.put("id", run.id());
        json.put("site", run.siteId());
        json.put("title", run.title());
        json.put("browser", run.browser());
        json.put("classes", run.classes());
        json.put("status", run.status().jsonName());
        json.put("startedAt", run.startedAt());
        json.put("endedAt", run.endedAt());
        json.put("running", run.running());
        // the English words for a reader of the file, the sentence for JTests, which says it in the page's language
        json.put("error", run.error().english());
        json.put("errorSaid", SaidJson.write(run.error()));
        // the counts, which the record computes, are kept too: the file reads on its own
        json.put("passed", run.passed());
        json.put("failed", run.failed());
        json.put("skipped", run.skipped());
        json.put("results", run.results().stream().map(result -> {
            Map<String, Object> one = Json.obj();
            one.put("testClass", result.testClass());
            one.put("testMethod", result.testMethod());
            one.put("displayName", result.displayName());
            one.put("status", result.outcome().jsonName());
            one.put("durationMs", result.durationMs());
            one.put("message", result.message());
            one.put("trace", result.trace());
            return one;
        }).toList());
        json.put("output", run.output());
        return json;
    }

    /** A run as the workspace kept it; a key it lacks — a run of JTests 1.0.0 has no browser nor test method — reads empty. */
    static RunRecord read(String siteId, Map<?, ?> json) {
        List<TestResult> results = json.get("results") instanceof List<?> list ? list.stream()
                .filter(Map.class::isInstance).<Map<?, ?>>map(Map.class::cast)
                .map(one -> new TestResult(text(one.get("testClass")), text(one.get("testMethod")), text(one.get("displayName")),
                        TestOutcome.fromJsonName(text(one.get("status"))),
                        one.get("durationMs") instanceof Number duration ? duration.longValue() : 0,
                        one.get("message") instanceof String message ? message : null,
                        one.get("trace") instanceof String trace ? trace : null))
                .toList() : List.of();
        return new RunRecord(text(json.get("id")), siteId, text(json.get("title")), text(json.get("browser")), texts(json.get("classes")),
                RunStatus.fromJsonName(text(json.get("status"))), text(json.get("startedAt")), text(json.get("endedAt")),
                text(json.get("running")), SaidJson.read(json.get("errorSaid"), text(json.get("error"))), results, texts(json.get("output")));
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }

    private static List<String> texts(Object value) {
        return value instanceof List<?> list ? list.stream().map(RunJson::text).toList() : List.of();
    }
}
