package org.jtools.jtests.core;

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

import java.util.Locale;
import java.util.Optional;

/**
 * The platforms JTests' distributions are made for, and so a ready-to-run suite and an integrated model: Linux and
 * Windows, on x64.
 */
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

    /** The platform an OS's name and architecture say, as Java names them; none when JTests is not made for it. */
    public static Optional<Platform> of(String osName, String osArch) {
        String os = osName.toLowerCase(Locale.ROOT), arch = osArch.toLowerCase(Locale.ROOT);
        if (!arch.equals("amd64") && !arch.equals("x86_64")) return Optional.empty();
        if (os.startsWith("linux")) return Optional.of(LINUX_X64);
        if (os.startsWith("windows")) return Optional.of(WINDOWS_X64);
        return Optional.empty();
    }
}
