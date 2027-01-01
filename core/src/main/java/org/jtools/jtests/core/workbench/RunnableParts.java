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

import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.Platform;

/**
 * What a ready-to-run suite carries besides its tests, taken from the JTests that exports it: the Java runtime it
 * runs on ({@code javaHome}), the Node.js Playwright's driver runs on with its licence, the program's jar — Playwright
 * for Java, JUnit, and {@code mainClass}, which runs the tests on a console —, and the licences of all of them: JTests'
 * own {@code licence}, its {@code notice}, and the folders of the libraries' licence texts, copied into the suite's
 * {@code licences/}. They exist for the platform this JTests runs on only, so a suite is made for that platform. The
 * program finds them where it runs, a distribution or a source build; core only checks they are all there.
 */
public record RunnableParts(Platform platform, Path javaHome, Path node, Path nodeLicence, Path programJar, String mainClass,
                            Path licence, Path notice, List<Path> licenceFolders) {

    public RunnableParts {
        licenceFolders = List.copyOf(licenceFolders);
    }
}
