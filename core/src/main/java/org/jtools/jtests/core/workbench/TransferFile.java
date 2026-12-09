package org.jtools.jtests.core.workbench;

/*-
 * #%L
 * JTests core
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JavaNames;
import org.jtools.jtests.core.step.InvalidStepException;

/**
 * A JTests file ({@code <site>-tests.jtests.json}): a site's tests and suites, to take them to another JTests, another
 * site, another environment. Readable JSON: what it is ({@code "format": "jtests-tests"} and its version), the JTests
 * that wrote it and when, the site's name and address — never its login —, its tests and its suites. A test JTests
 * wrote and nobody edited is its plan, in the shape the workspace keeps it ({@link PlanJson}): the JTests importing
 * it writes its Java. Any other — written or edited by hand, or saved before plans were kept — is its Java source,
 * marked {@code "kind": "java"}: code that runs wherever it is imported. A suite is its name, title and tests.
 *
 * <p>Read back, the whole file is checked before anything of it is imported: a class name JTests can use for every
 * test and suite, once; every plan through {@link PlanJson}'s checks, a model's answer's — a file is not trusted more
 * than a model. A plan entry's Java, should the file hold one, is never read.
 */
record TransferFile(String jtests, String exportedAt, String siteName, String siteUrl, List<TransferredTest> tests, List<TestSuite> suites) {

    /** What a JTests file says it is. */
    static final String FORMAT = "jtests-tests";
    /** The version of the format this JTests writes, and the newest it reads. */
    static final int VERSION = 1;
    /** The largest file read: a site's tests are some kilobytes each. */
    static final int MAX_CHARACTERS = 8_000_000;
    static final String PLAN = "plan", JAVA = "java";

    TransferFile {
        tests = List.copyOf(tests);
        suites = List.copyOf(suites);
    }

    /**
     * A test of the file: its plan — what was asked, when it was made —; or, {@code plan} null, its Java {@code source}
     * and {@code note}, why it has no plan (written by hand, edited by hand, saved without its plan).
     */
    record TransferredTest(String name, String request, String created, TestPlan plan, String source, String note) {

        static TransferredTest ofPlan(String name, String request, String created, TestPlan plan) {
            return new TransferredTest(name, request, created, plan, null, null);
        }

        static TransferredTest ofJava(String name, String request, String created, String source, String note) {
            return new TransferredTest(name, request, created, null, source, note);
        }

        /** Whether it is Java from the file: code JTests did not write, which runs when the test runs. */
        boolean isJava() { return plan == null; }
    }

    /** The file's text: an object per line of indentation, for a person to read. */
    String write() {
        Map<String, Object> json = Json.obj();
        json.put("format", FORMAT);
        json.put("formatVersion", VERSION);
        json.put("jtests", jtests);
        json.put("exportedAt", exportedAt);
        Map<String, Object> site = Json.obj();
        site.put("name", siteName);
        site.put("url", siteUrl);
        json.put("site", site);
        json.put("tests", tests.stream().map(test -> {
            Map<String, Object> one = Json.obj();
            one.put("name", test.name());
            one.put("kind", test.isJava() ? JAVA : PLAN);
            one.put("request", test.request());
            one.put("created", test.created());
            if (test.isJava()) {
                one.put("note", test.note());
                one.put("source", test.source());
            } else {
                one.put("plan", PlanJson.of(test.plan()));
            }
            return one;
        }).toList());
        json.put("suites", suites.stream().map(suite -> {
            Map<String, Object> one = Json.obj();
            one.put("name", suite.name());
            one.put("title", suite.title());
            one.put("tests", suite.tests());
            return one;
        }).toList());
        StringBuilder text = new StringBuilder();
        pretty(text, json, "");
        return text.append('\n').toString();
    }

    /** A JTests file's text, checked as a whole: refused, with why, when it is not one, or holds what JTests would not import. */
    static TransferFile read(String text) {
        if (text == null || text.isBlank()) throw refused("the file is empty.");
        if (text.length() > MAX_CHARACTERS) throw refused("it is larger than a JTests file can be (" + MAX_CHARACTERS / 1_000_000 + " MB).");
        Object parsed;
        try {
            parsed = Json.parse(text.strip());
        } catch (IllegalArgumentException | StackOverflowError notJson) {
            throw refused("it is not JSON.");
        }
        if (!(parsed instanceof Map<?, ?> json) || !FORMAT.equals(json.get("format"))) {
            throw refused("it does not say \"format\": \"" + FORMAT + "\".");
        }
        if (!(json.get("formatVersion") instanceof Number version) || version.doubleValue() != Math.rint(version.doubleValue()) || version.intValue() < 1) {
            throw refused("its \"formatVersion\" is not a version.");
        }
        if (version.intValue() > VERSION) {
            throw new JTestsException("This file was written by a newer JTests (its format " + version.intValue() + "; this JTests reads "
                    + VERSION + "): update JTests to import it.");
        }
        Map<?, ?> site = json.get("site") instanceof Map<?, ?> given ? given : Map.of();
        Set<String> names = new HashSet<>();
        List<TransferredTest> tests = new ArrayList<>();
        for (Object item : list(json, "tests")) {
            TransferredTest test = test(item);
            if (!names.add(test.name())) throw refused("it holds two tests named " + test.name() + ".");
            tests.add(test);
        }
        List<TestSuite> suites = new ArrayList<>();
        for (Object item : list(json, "suites")) {
            TestSuite suite = suite(item);
            if (!names.add(suite.name())) throw refused("it holds two tests or suites named " + suite.name() + ".");
            suites.add(suite);
        }
        if (tests.isEmpty() && suites.isEmpty()) throw refused("it holds no test nor suite.");
        return new TransferFile(string(json.get("jtests")), string(json.get("exportedAt")), string(site.get("name")), string(site.get("url")), tests, suites);
    }

    private static TransferredTest test(Object item) {
        if (!(item instanceof Map<?, ?> test)) throw refused("a test is not an object.");
        String name = name(test.get("name"), "test");
        String request = string(test.get("request")), created = string(test.get("created"));
        Object kind = test.get("kind");
        if (PLAN.equals(kind)) {
            if (!(test.get("plan") instanceof Map<?, ?> plan)) throw refused("the test " + name + " has no plan.");
            try {
                return TransferredTest.ofPlan(name, request, created, PlanJson.read(name, request, plan));
            } catch (InvalidStepException | RuntimeException notAPlan) {
                throw refused("the plan of " + name + " is not one JTests can take: " + notAPlan.getMessage());
            }
        }
        if (JAVA.equals(kind)) {
            if (!(test.get("source") instanceof String source) || source.isBlank()) throw refused("the test " + name + " has no Java source.");
            return TransferredTest.ofJava(name, request, created, source, string(test.get("note")));
        }
        throw refused("the test " + name + " is neither a plan nor Java (its \"kind\").");
    }

    private static TestSuite suite(Object item) {
        if (!(item instanceof Map<?, ?> suite)) throw refused("a suite is not an object.");
        String name = name(suite.get("name"), "suite");
        List<String> tests = new ArrayList<>();
        if (suite.get("tests") instanceof List<?> listed) for (Object test : listed) tests.add(name(test, "test of the suite " + name));
        if (tests.isEmpty()) throw refused("the suite " + name + " has no test.");
        String title = string(suite.get("title")).strip();
        return new TestSuite(name, title.isEmpty() ? name : title, tests);
    }

    /** A test's or a suite's name, as JTests takes it for a class ({@link JavaNames}). */
    private static String name(Object value, String what) {
        String name = value instanceof String given ? given : null;
        String refusal = JavaNames.refusal(name);
        if (refusal != null) throw refused("the name of a " + what + ": " + refusal);
        return name;
    }

    private static List<?> list(Map<?, ?> json, String key) {
        Object value = json.get(key);
        if (value == null) return List.of();
        if (value instanceof List<?> list) return list;
        throw refused("its \"" + key + "\" is not a list.");
    }

    private static String string(Object value) { return value instanceof String text ? text : ""; }

    private static JTestsException refused(String why) {
        return new JTestsException("This is not a JTests file JTests can import: " + why);
    }

    /** JSON with each object's fields and each list's items on lines of their own, indented. */
    private static void pretty(StringBuilder out, Object value, String indent) {
        String inner = indent + "  ";
        if (value instanceof Map<?, ?> map && !map.isEmpty()) {
            out.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> field : map.entrySet()) {
                out.append(inner).append(Json.string(String.valueOf(field.getKey()))).append(": ");
                pretty(out, field.getValue(), inner);
                out.append(++i < map.size() ? ",\n" : "\n");
            }
            out.append(indent).append('}');
        } else if (value instanceof List<?> list && !list.isEmpty()) {
            out.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                out.append(inner);
                pretty(out, list.get(i), inner);
                out.append(i + 1 < list.size() ? ",\n" : "\n");
            }
            out.append(indent).append(']');
        } else {
            Json.write(out, value);
        }
    }
}
