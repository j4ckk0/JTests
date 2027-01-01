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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/**
 * This JTests' version, and the versions of the libraries it compiles and runs the saved tests with: JUnit's (the
 * version of its BOM, {@code org.junit:junit-bom}, which gives Jupiter's and the Platform suite's) and Playwright for
 * Java's. Maven writes them into {@code versions.properties} as core is built, from the poms' {@code project.version},
 * {@code junit.version} and {@code playwright.version}: they are said once, there. An exported project names them,
 * so that it compiles its tests against what JTests compiled them with.
 */
public final class Versions {

    private static final Properties BUILT = load();

    /** JTests' own version: what wrote an exported file. */
    public static final String JTESTS = BUILT.getProperty("jtests");
    /** JUnit's: its BOM's version, Jupiter's too ({@code org.junit.jupiter:junit-jupiter}). */
    public static final String JUNIT = BUILT.getProperty("junit");
    /** Playwright for Java's ({@code com.microsoft.playwright:playwright}). */
    public static final String PLAYWRIGHT = BUILT.getProperty("playwright");

    private Versions() {}

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream in = Versions.class.getResourceAsStream("versions.properties")) {
            if (in == null) throw new IllegalStateException("versions.properties is missing: core was not built by Maven");
            properties.load(in);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        return properties;
    }
}
