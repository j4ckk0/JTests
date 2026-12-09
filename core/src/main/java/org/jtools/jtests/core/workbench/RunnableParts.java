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

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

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

    /** The platforms a ready-to-run suite is made for: those JTests' distributions are made for. */
    public enum Platform {
        LINUX_X64("linux", ".tar.gz", "Linux x64"), WINDOWS_X64("windows", ".zip", "Windows x64");

        private final String id;
        private final String extension;
        private final String shown;

        Platform(String id, String extension, String shown) {
            this.id = id;
            this.extension = extension;
            this.shown = shown;
        }

        /** As a file name says it, like a distribution's: {@code linux}, {@code windows}. */
        public String id() { return id; }

        /** The archive's extension: a tar.gz keeps the executables' mode on Linux; Windows opens a zip itself. */
        public String extension() { return extension; }

        /** As a person reads it: {@code Linux x64}. */
        public String shown() { return shown; }

        public boolean isWindows() { return this == WINDOWS_X64; }

        /** The platform this JVM runs on, when a suite can be made for it: Linux or Windows, on x64. */
        public static Optional<Platform> current() {
            return of(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
        }

        static Optional<Platform> of(String osName, String osArch) {
            String os = osName.toLowerCase(Locale.ROOT), arch = osArch.toLowerCase(Locale.ROOT);
            if (!arch.equals("amd64") && !arch.equals("x86_64")) return Optional.empty();
            if (os.startsWith("linux")) return Optional.of(LINUX_X64);
            if (os.startsWith("windows")) return Optional.of(WINDOWS_X64);
            return Optional.empty();
        }
    }
}
