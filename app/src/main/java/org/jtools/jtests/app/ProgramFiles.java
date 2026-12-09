package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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
import java.util.List;

import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.workbench.RunnableParts;
import org.jtools.jtests.runner.ConsoleRunner;

/**
 * Where the files this program runs on are, for a ready-to-run suite to carry them ({@link RunnableParts}): its Java
 * runtime ({@code java.home}), the Node.js its Playwright uses ({@link PlaywrightInstallation}), its jar, and their
 * licences, laid out as its distribution's assembly lays them out (app/src/assembly/base-*.xml).
 * <ul>
 *   <li>In a distribution, beside {@code jtests.jar}: {@code licences/}, {@code LICENSE}, {@code NOTICE}; the
 *       runtime is {@code jre/} with its {@code legal/}, Node.js {@code node/} with its {@code LICENSE}.</li>
 *   <li>From a source build, {@code app/target/jtests.jar}: the licences of the jar's libraries where the build puts
 *       them ({@code app/target/dist/licences}), with {@code app/src/licences} and the project's {@code LICENSE} and
 *       {@code NOTICE}; the runtime is the JDK it runs on ({@code external/jdk}), Node.js {@code external/node}'s.</li>
 * </ul>
 * Anything else — a JTests run from its classes, as in its own tests — has no jar to carry: refused, with why.
 */
final class ProgramFiles {

    private ProgramFiles() {}

    /** This program's parts: its jar found from its own classes, its runtime, its Node.js. */
    static RunnableParts find() {
        Path jar;
        try {
            jar = Path.of(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath();
        } catch (URISyntaxException | RuntimeException unknown) {
            throw new JTestsException("A ready-to-run suite carries JTests' jar, and this JTests cannot tell where its jar is.");
        }
        Path node;
        try {
            node = PlaywrightInstallation.find().node().toAbsolutePath();
        } catch (BrowserException missing) {
            throw new JTestsException(missing.getMessage());
        }
        return find(jar, Path.of(System.getProperty("java.home")).toAbsolutePath(), node);
    }

    /** The parts of a program whose code is {@code jar}, running on {@code javaHome}, its Playwright on {@code node}. */
    static RunnableParts find(Path jar, Path javaHome, Path node) {
        RunnableParts.Platform platform = RunnableParts.Platform.current().orElseThrow(() -> new JTestsException(
                "A ready-to-run suite carries the Java runtime and the Node.js of the computer it is made on, and is made on Linux x64 or "
                        + "Windows x64 only: this is " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + "."));
        if (!Files.isRegularFile(jar) || !jar.getFileName().toString().endsWith(".jar")) {
            throw new JTestsException("A ready-to-run suite carries JTests' jar, and this JTests runs from its classes (" + jar
                    + "): run its jar — a distribution's, or app/target/jtests.jar once built.");
        }
        Path folder = jar.getParent();
        Path nodeLicence = Files.isRegularFile(node.resolveSibling("LICENSE")) ? node.resolveSibling("LICENSE")
                : node.getParent().resolveSibling("LICENSE");
        if (Files.isDirectory(folder.resolve("licences"))) {
            // a distribution: what its assembly put beside the jar
            return new RunnableParts(platform, javaHome, node, nodeLicence, jar, ConsoleRunner.class.getName(),
                    folder.resolve("LICENSE"), folder.resolve("NOTICE"), List.of(folder.resolve("licences")));
        }
        Path app = folder.getParent(), project = app == null ? null : app.getParent();
        if (project == null || !folder.getFileName().toString().equals("target") || !Files.isDirectory(app.resolve("src/licences"))) {
            throw new JTestsException("A ready-to-run suite carries the licences of the libraries in JTests' jar, and none is beside " + jar
                    + ": neither licences/, as in a distribution, nor a source build's app/target.");
        }
        Path built = folder.resolve("dist/licences");
        if (!Files.isDirectory(built)) {
            throw new JTestsException("A ready-to-run suite carries the licences of the libraries in JTests' jar, which the build collects in "
                    + built + ", and they are not there: build JTests again (scripts/linux/build.sh).");
        }
        return new RunnableParts(platform, javaHome, node, nodeLicence, jar, ConsoleRunner.class.getName(),
                project.resolve("LICENSE"), project.resolve("NOTICE"), List.of(built, app.resolve("src/licences")));
    }
}
