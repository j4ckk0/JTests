package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jtools.jtests.core.port.Browser.BrowserException;

/**
 * Where Playwright's driver finds what it runs on. In a project: external/'s Node.js and Chromium (scripts/linux/setup.sh),
 * never the machine's. In a distribution: the Node.js in node/ beside the jar, and no browser — Playwright's Chromium is
 * Google's Chrome for Testing, not ours to redistribute — so it drives an installed Chrome or Edge ({@link InstalledBrowsers}).
 * Playwright's {@code driver} jar brings the driver's JavaScript. The system properties {@value #NODE_PROPERTY} and
 * {@value #BROWSERS_PROPERTY} name others.
 */
public record PlaywrightInstallation(Path node, Path browsers) {

    public static final String NODE_PROPERTY = "jtests.node";
    public static final String BROWSERS_PROPERTY = "jtests.browsers";
    /** How far above the working folder and the program's jar the project's external/ is looked for: a module's target/test-classes is three below it. */
    private static final int LEVELS_UP = 4;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("windows");

    /** The installation this program uses: the system properties', else a project's external/, else a distribution's node/. */
    public static PlaywrightInstallation find() throws BrowserException {
        String node = System.getProperty(NODE_PROPERTY), browsers = System.getProperty(BROWSERS_PROPERTY);
        if (node != null) return new PlaywrightInstallation(Path.of(node), browsers == null ? null : Path.of(browsers));
        List<Path> roots = candidateRoots();
        for (Path root : roots) {
            Optional<PlaywrightInstallation> found = in(root.resolve("external"));
            if (found.isPresent()) return found.get();
        }
        for (Path root : roots) {
            Optional<PlaywrightInstallation> found = inDistribution(root);
            if (found.isPresent()) return found.get();
        }
        throw new BrowserException("Playwright's Node.js was not found: in a project, run scripts/linux/setup.sh "
                + "(scripts\\windows\\setup.bat); a distribution carries it in node/, beside jtests.jar.");
    }

    /** The installation under a project's external/, when its Node.js and Chromium are there. */
    static Optional<PlaywrightInstallation> in(Path external) {
        Path node = external.resolve(WINDOWS ? "node/node.exe" : "node/bin/node");
        Path browsers = external.resolve("playwright/browsers");
        return Files.isExecutable(node) && Files.isDirectory(browsers)
                ? Optional.of(new PlaywrightInstallation(node, browsers)) : Optional.empty();
    }

    /** The installation of a distribution: the Node.js it carries in node/, beside the program's jar; no browser. */
    static Optional<PlaywrightInstallation> inDistribution(Path folder) {
        Path node = folder.resolve(WINDOWS ? "node/node.exe" : "node/node");
        return Files.isExecutable(node) ? Optional.of(new PlaywrightInstallation(node, null)) : Optional.empty();
    }

    /** Whether Playwright's own Chromium is installed: a project's. A distribution drives an installed Chrome or Edge. */
    public boolean hasChromium() { return browsers != null; }

    /**
     * The browser Build, demos and tests run in: the one asked for (null: none); else Playwright's Chromium in a
     * project; else, in a distribution, the Chrome or Edge installed — refused, with what to do, when there is none.
     */
    public PlaywrightBrowser.Channel channel(PlaywrightBrowser.Channel asked) throws BrowserException {
        if (asked == PlaywrightBrowser.Channel.CHROMIUM && !hasChromium()) {
            throw new BrowserException("This JTests carries no Chromium: start it with --browser chrome or --browser msedge.");
        }
        if (asked != null) return asked;
        if (hasChromium()) return PlaywrightBrowser.Channel.CHROMIUM;
        return InstalledBrowsers.preferred().orElseThrow(() -> new BrowserException(
                "JTests drives the Chrome or Edge of this computer, and found neither: install Google Chrome or Microsoft Edge."));
    }

    /**
     * What the driver is started with: this Node.js, these browsers if any, and no download — a missing browser is
     * an error that names setup, not 700 MB fetched behind the user's back.
     */
    public Map<String, String> environment() {
        Map<String, String> environment = new HashMap<>();
        environment.put("PLAYWRIGHT_NODEJS_PATH", node.toAbsolutePath().toString());
        if (browsers != null) environment.put("PLAYWRIGHT_BROWSERS_PATH", browsers.toAbsolutePath().toString());
        environment.put("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1");
        return Map.copyOf(environment);
    }
    private static List<Path> candidateRoots() {
        List<Path> roots = new ArrayList<>();
        addWithParents(roots, Path.of("").toAbsolutePath());
        try {
            Path code = Path.of(PlaywrightInstallation.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            addWithParents(roots, code.toAbsolutePath().getParent());
        } catch (URISyntaxException | RuntimeException unknown) {
            // a class loaded from nowhere a path names: the working folder is all there is to search
        }
        return roots;
    }

    private static void addWithParents(List<Path> roots, Path from) {
        Path folder = from;
        for (int level = 0; level <= LEVELS_UP && folder != null; level++, folder = folder.getParent()) {
            if (!roots.contains(folder)) roots.add(folder);
        }
    }
}
