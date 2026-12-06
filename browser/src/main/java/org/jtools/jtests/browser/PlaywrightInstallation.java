package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;

/**
 * Where Playwright's driver finds what it runs on: the Node.js that runs it and the Chromium it drives — those of
 * the project, deployed into external/ by scripts/linux/setup.sh, never the machine's. Playwright for Java brings the
 * driver's JavaScript itself (its {@code driver} jar); its Node.js for every platform (the driver-bundle) is left out.
 * The system properties {@value #NODE_PROPERTY} and {@value #BROWSERS_PROPERTY} name others.
 */
public record PlaywrightInstallation(Path node, Path browsers) {

    public static final String NODE_PROPERTY = "jtests.node";
    public static final String BROWSERS_PROPERTY = "jtests.browsers";
    /** How far above the working folder and the program's jar the project's external/ is looked for: app/target is two below it. */
    private static final int LEVELS_UP = 4;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("windows");

    /** The installation this program uses: the system properties', else the project's external/ found above it. */
    public static PlaywrightInstallation find() throws BrowserException {
        String node = System.getProperty(NODE_PROPERTY), browsers = System.getProperty(BROWSERS_PROPERTY);
        if (node != null && browsers != null) return new PlaywrightInstallation(Path.of(node), Path.of(browsers));
        for (Path root : candidateRoots()) {
            Optional<PlaywrightInstallation> found = in(root.resolve("external"));
            if (found.isPresent()) return found.get();
        }
        throw new BrowserException("Playwright's Node.js and Chromium were not found: run scripts/linux/setup.sh "
                + "(scripts\\windows\\setup.bat), which installs them into external/.");
    }

    /** The installation under a project's external/, when its Node.js and Chromium are there. */
    static Optional<PlaywrightInstallation> in(Path external) {
        Path node = external.resolve(WINDOWS ? "node/node.exe" : "node/bin/node");
        Path browsers = external.resolve("playwright/browsers");
        return Files.isExecutable(node) && Files.isDirectory(browsers)
                ? Optional.of(new PlaywrightInstallation(node, browsers)) : Optional.empty();
    }

    /**
     * What the driver is started with: this Node.js, these browsers, and no download — a missing browser is an error
     * that names setup, not 700 MB fetched behind the user's back.
     */
    public Map<String, String> environment() {
        return Map.of("PLAYWRIGHT_NODEJS_PATH", node.toAbsolutePath().toString(),
                "PLAYWRIGHT_BROWSERS_PATH", browsers.toAbsolutePath().toString(),
                "PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1");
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
