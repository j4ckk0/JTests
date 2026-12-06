package org.jtools.jtests.core.script;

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

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The names of saved tests and suites: each is a Java class and a file of the workspace, so a name is a plain Java
 * identifier — a capital letter, then letters and digits, nothing that could name a folder — and none of the classes
 * a test imports, which it would hide.
 */
public final class JavaNames {

    private static final Pattern CLASS_NAME = Pattern.compile("[A-Z][A-Za-z0-9]{0,63}");
    /** What a generated test or suite imports, and java.lang's commonest: a test of that name would not compile. */
    static final Set<String> TAKEN = Set.of("Playwright", "Browser", "BrowserType", "BrowserContext", "Page", "Locator",
            "AriaRole", "PlaywrightAssertions", "Test", "BeforeAll", "AfterAll", "BeforeEach", "AfterEach", "DisplayName",
            "Assumptions", "Suite", "SuiteDisplayName", "SelectClasses", "String", "System", "Double", "Object", "Math",
            "Integer", "Boolean", "Override", "Exception", "Error", "Thread", "Class", "Record", "Enum");
    private static final Set<String> KEYWORDS = Set.of("Record", "Var", "Yield", "Sealed", "Permits");

    private JavaNames() {}

    /** Whether a name can be a saved test's or suite's: say why not, or nothing. */
    public static String refusal(String name) {
        if (name == null || !CLASS_NAME.matcher(name).matches()) {
            return "\"" + name + "\" is not a name JTests can use: a capital letter, then letters and digits (OrderTea, LoginSmoke2).";
        }
        if (TAKEN.contains(name) || KEYWORDS.contains(name)) return "\"" + name + "\" is the name of a class the tests use: choose another.";
        return null;
    }

    /** A class name made of a request's first words: "Order 3 boxes of tea!" is OrderThreeBoxesOfTea, more or less. */
    public static String fromWords(String words) {
        String plain = Normalizer.normalize(words == null ? "" : words, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        StringBuilder name = new StringBuilder();
        for (String word : plain.split("[^A-Za-z0-9]+")) {
            if (word.isEmpty() || name.length() >= 48) continue;
            name.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        String candidate = name.isEmpty() || !Character.isLetter(name.charAt(0)) ? "Test" + name : name.toString();
        return refusal(candidate) == null ? candidate : candidate + "Test";
    }

    /** The test method of a class: its name with a small first letter. */
    static String methodName(String className) {
        return Character.toLowerCase(className.charAt(0)) + className.substring(1);
    }
}
