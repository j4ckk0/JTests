package org.jtools.jtests.core.script;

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
import java.util.HashMap;
import java.util.Map;

import org.jtools.jtests.core.Credentials;

/**
 * The environment a saved test reads, the contract between the tests {@link JUnitTestWriter} writes and the runs
 * that start them: the variables' names, and the environment of a run.
 */
public final class TestEnvironment {

    /**
     * The site's address: the test opens it, and goes to each of its pages at its path on that address's origin —
     * the same site in another environment. Only the origin changes: a site served under another path there
     * ({@code /shop/}) is not followed. Unset, the address the test was made with.
     */
    public static final String SITE_URL = "JTESTS_SITE_URL";
    public static final String USERNAME = "JTESTS_USERNAME";
    public static final String PASSWORD = "JTESTS_PASSWORD";
    /** {@code false} shows the browser; by default a test runs without a window. */
    public static final String HEADLESS = "JTESTS_HEADLESS";
    /** Milliseconds between Playwright's actions, to watch a test. */
    public static final String SLOW_MO = "JTESTS_SLOW_MO";
    /** {@code chrome} or {@code msedge}: this computer's browser instead of Playwright's Chromium. */
    public static final String CHANNEL = "JTESTS_BROWSER_CHANNEL";
    /** The folder where a step that fails leaves a screenshot of the page: the run's, in the workspace. */
    public static final String REPORT_DIR = "JTESTS_REPORT_DIR";
    /**
     * The folder where a test that fails leaves its trace and what the browser told, as they were: JTests' own runs
     * only, which scrub them of the login once the run has ended (RunEvidence) and show them only then.
     */
    public static final String EVIDENCE_DIR = "JTESTS_EVIDENCE_DIR";
    /** The folder, in the evidence folder, where the browser writes the trace it records: deleted with it, never shown. */
    public static final String TRACES_IN_PROGRESS = "traces-in-progress";
    /**
     * How a failed test names what it leaves, after its class: its step's screenshot {@code OrderTea-step-3.png}, its
     * trace {@code OrderTea-trace.zip}, what the browser told {@code OrderTea-browser.log}.
     */
    public static final String SCREENSHOT_OF_STEP = "-step-", SCREENSHOT = ".png", TRACE = "-trace.zip", BROWSER_LOG = "-browser.log";
    /** The pause between actions of a watched run: slow enough to follow each step. */
    public static final String WATCHED_SLOW_MO = "500";

    private TestEnvironment() {}

    /** Whether a test's source reads the site's login, which its run must then be given. */
    public static boolean readsLogin(String source) {
        return source.contains(reading(USERNAME)) || source.contains(reading(PASSWORD));
    }

    /**
     * The browser's part, which the program supplies: Playwright's own variables ({@code playwright}) and the
     * installed browser to drive, {@code channel}, or none for Playwright's Chromium.
     */
    public static Map<String, String> forBrowser(Map<String, String> playwright, String channel) {
        Map<String, String> environment = new HashMap<>(playwright);
        if (channel != null && !channel.isEmpty()) environment.put(CHANNEL, channel);
        return Map.copyOf(environment);
    }

    /**
     * A run's: the browser's part, the site's address now ({@code siteUrl}: the tests go there, wherever they were
     * made), the login when the tests read it ({@link Credentials#none()} otherwise), watched or not, the folder its
     * failures' screenshots go to, and the one their traces and browser logs go to before they are scrubbed.
     */
    public static Map<String, String> forRun(Map<String, String> browser, String siteUrl, Credentials login, boolean watch,
                                             Path reports, Path evidence) {
        Map<String, String> environment = new HashMap<>(browser);
        environment.put(SITE_URL, siteUrl);
        environment.put(REPORT_DIR, reports.toAbsolutePath().toString());
        environment.put(EVIDENCE_DIR, evidence.toAbsolutePath().toString());
        if (!login.isEmpty()) {
            environment.put(USERNAME, login.username());
            environment.put(PASSWORD, login.password());
        }
        environment.put(HEADLESS, watch ? "false" : "true");
        if (watch) environment.put(SLOW_MO, WATCHED_SLOW_MO);
        return environment;
    }

    private static String reading(String variable) {
        return "System.getenv(" + JUnitTestWriter.literal(variable) + ")";
    }
}
