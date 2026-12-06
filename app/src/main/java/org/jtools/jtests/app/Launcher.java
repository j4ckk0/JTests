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

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.jtools.framework.app.WebApp;
import org.jtools.jtests.api.JTestsApi;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.GuidedBrowser.BrowserException;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.jtools.jtests.model.ModelCatalogue;
import org.jtools.jtests.runner.JUnitTestExecutor;

/**
 * The program: JToolsFramework's {@link WebApp} — the command line, jtests.ini, the browser, the stop once the last
 * page is closed — serving JTests's API, with the guide's browser (Playwright), the language models, the workspace and
 * the test runner wired in. {@code --help} lists the options; {@code --browser chrome|msedge} guides and runs the tests
 * in the Chrome or Edge of this computer instead of the project's Chromium, {@code --headless} guides without a
 * window (a trial, a machine with no display), {@code --workspace DIR} keeps the sites and tests elsewhere than
 * ~/.jtests/workspace.
 */
public final class Launcher {

    /** The port when neither the command line, the Settings menu nor jtests.ini names one: the root pom's jtools.app.port (LauncherTest checks). */
    static final int DEFAULT_PORT = 8096;

    private static PlaywrightBrowser.Channel channel = PlaywrightBrowser.Channel.CHROMIUM;
    private static boolean headless;
    private static Path workspace = Path.of(System.getProperty("user.home"), ".jtests", "workspace");

    private Launcher() {}

    public static void main(String[] args) {
        AtomicReference<JTests> application = new AtomicReference<>();
        WebApp.named(JTests.NAME).id("jtests").defaultPort(DEFAULT_PORT)
                .option("--browser", "NAME", "the browser guides and tests run in: chromium (the project's, by default), chrome or msedge (this computer's)",
                        name -> channel = PlaywrightBrowser.Channel.named(name))
                .flag("--headless", "guide without a browser window (a trial, a machine with no display)", () -> headless = true)
                .option("--workspace", "DIR", "the folder of the sites and their tests (default: ~/.jtests/workspace)",
                        dir -> workspace = Path.of(dir))
                // made once the command line is read: it names the workspace and the browser
                .endpoints(server -> JTestsApi.endpoints(server, application.updateAndGet(made -> made != null ? made : application())))
                .onStop(() -> {
                    if (application.get() != null) application.get().close();
                })
                .launch(args);
    }

    private static JTests application() {
        Workbench workbench = new Workbench(new Workspace(workspace), new JUnitTestExecutor(), Launcher::testEnvironment);
        return new JTests(() -> PlaywrightBrowser.launcher(PlaywrightInstallation.find(), headless, channel).launch(),
                new ModelCatalogue(), new PreferencesModelSettingsStore(), workbench);
    }

    /** What the tests' JVM is given to find Playwright's driver and browser, and the browser to run in. */
    private static Map<String, String> testEnvironment() {
        try {
            Map<String, String> environment = new HashMap<>(PlaywrightInstallation.find().environment());
            if (channel != PlaywrightBrowser.Channel.CHROMIUM) {
                environment.put(PlaywrightTestWriter.CHANNEL_VARIABLE, channel.name().toLowerCase(Locale.ROOT));
            }
            return environment;
        } catch (BrowserException missing) {
            throw new JTestsException(missing.getMessage());
        }
    }
}
