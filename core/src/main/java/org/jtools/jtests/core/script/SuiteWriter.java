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

import java.util.List;
import java.util.stream.Collectors;

/**
 * Writes a suite as a JUnit Platform suite class: its tests selected in their order. Derived from the suite's list
 * (the workspace's), written again whenever the list changes — the list is what a suite is, this its Java face.
 */
public final class SuiteWriter {

    private SuiteWriter() {}

    public static String write(String className, String title, List<String> testClasses) {
        return "// A suite written by JTests: " + PlaywrightTestWriter.comment(title) + "\n"
                + "//\n"
                + "// The JUnit Platform's suite engine (org.junit.platform:junit-platform-suite) runs its tests in this order.\n"
                + "import org.junit.platform.suite.api.SelectClasses;\n"
                + "import org.junit.platform.suite.api.Suite;\n"
                + "import org.junit.platform.suite.api.SuiteDisplayName;\n\n"
                + "@Suite\n"
                + "@SuiteDisplayName(" + PlaywrightTestWriter.literal(title.isBlank() ? className : title) + ")\n"
                + "@SelectClasses({" + testClasses.stream().map(test -> test + ".class").collect(Collectors.joining(", ")) + "})\n"
                + "class " + className + " {\n"
                + "}\n";
    }
}
