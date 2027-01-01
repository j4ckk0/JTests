package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jtools.framework.app.WebApp;
import org.jtools.jtests.api.JTestsApi;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.browser.TraceViewerServer;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.jtools.jtests.model.ModelProviders;
import org.jtools.jtests.runner.JUnitTestExecutor;

/**
 * The program: JToolsFramework's {@link WebApp} — the command line, jtests.ini, the browser, the stop once the last
 * page is closed — serving JTests's API, with Build's browser (Playwright), the language models, the workspace, the
 * test runner and the files a ready-to-run suite carries ({@link ProgramFiles}) wired in. {@code --help} lists the
 * options; {@link PlaywrightInstallation#channel} says which browser Build, demos and tests run in. A command's name
 * first ({@code jtests run}, {@code demo}, {@code movie}) runs that command in the terminal instead ({@link Commands}).
 */
public final class Launcher {

    /** The port when neither the command line, the Settings menu nor jtests.ini names one: the root pom's jtools.app.port (LauncherTest checks). */
    static final int DEFAULT_PORT = 8096;

    /** The browser asked for on the command line; none: the project's Chromium, else an installed Chrome or Edge. */
    private static PlaywrightBrowser.Channel asked;
    private static boolean headless;
    private static Path workspace = Path.of(System.getProperty("user.home"), ".jtests", "workspace");

    private Launcher() {}

    public static void main(String[] args) {
        // "jtests run …", "jtests demo …", "jtests movie …": done from the terminal, without the page
        if (Commands.named(args).isPresent()) {
            System.exit(command(args));
            return;
        }
        AtomicReference<JTests> application = new AtomicReference<>();
        WebApp.named(JTests.NAME).id("jtests").defaultPort(DEFAULT_PORT)
                .option("--browser", "NAME", "the browser Build, demos and tests run in: chrome or msedge (this computer's; by default Chrome, else Edge), or chromium (a project's own)",
                        name -> asked = PlaywrightBrowser.Channel.named(name))
                .flag("--headless", "never open a browser window, not even for a demo (a trial, a machine with no display)", () -> headless = true)
                .option("--workspace", "DIR", "the folder of the sites and their tests (default: ~/.jtests/workspace)",
                        dir -> workspace = Path.of(dir))
                // the page's texts, in English and French: Settings ▸ Language
                .catalogue(JTestsApi.TEXTS)
                // made once the command line is read: it names the workspace and the browser
                .endpoints(server -> JTestsApi.endpoints(server, application.updateAndGet(made -> made != null ? made : application(true))))
                // in the JVM's shutdown: what kills processes first, each on its own — one that fails stops not the rest
                .onStop(() -> {
                    stopQuietly(MODELS::close);
                    if (application.get() != null) stopQuietly(application.get()::close);
                })
                .launch(args);
    }

    private static final ModelProviders MODELS = new ModelProviders();

    /** A command of the terminal ({@link Commands}) run with the program wired as for its page: its exit status. */
    private static int command(String[] args) {
        Commands.Asked command;
        try {
            command = Commands.read(args);
            if (command.browser() != null) asked = PlaywrightBrowser.Channel.named(command.browser());
        } catch (Commands.Help help) {
            System.out.print(Commands.USAGE_TEXT);
            return Commands.OK;
        } catch (IllegalArgumentException wrong) {
            System.err.println(wrong.getMessage());
            System.err.print(Commands.USAGE_TEXT);
            return Commands.USAGE;
        }
        headless = command.headless();
        workspace = command.workspace();
        // the program's own messages are the log's, kept off a terminal that shows the command's
        Logger.getLogger("").setLevel(Level.WARNING);
        JTests application = application(false);
        Thread closing = Thread.ofPlatform().unstarted(() -> {
            stopQuietly(application::close);
            stopQuietly(MODELS::close);
        });
        // Ctrl+C: the browser and a run under way closed all the same
        Runtime.getRuntime().addShutdownHook(closing);
        return new Commands(System.out, System.getenv(), System.console()).run(command, application);
    }

    private static void stopQuietly(Runnable stop) {
        try {
            stop.run();
        } catch (RuntimeException failed) {
            // the program is ending: what could not be closed goes with it
        }
    }

    /**
     * The program on the workspace: the page's ({@code page}), or a command's from the terminal, which may run while the
     * page's program runs a suite on the same workspace.
     */
    private static JTests application(boolean page) {
        Workspace files = new Workspace(workspace);
        // the page's program starts with no run under way: a raw folder left is a run it quit during, never scrubbed;
        // a terminal command leaves them, one of them may be the page's run under way
        if (page) {
            try {
                files.deleteUnendedRunFiles();
            } catch (RuntimeException left) {
                Logger.getLogger(Launcher.class.getName()).warning(() -> "the raw files of runs that never ended are left: " + left.getMessage());
            }
        }
        Workbench workbench = new Workbench(files, new JUnitTestExecutor(), Launcher::testEnvironment, ProgramFiles::find);
        workbench.useTraceViewer(new TraceViewerServer());
        return new JTests(browsers(), MODELS, new PreferencesModelSettingsStore(), workbench);
    }

    /** The browsers of the channel asked for, the installation found when one opens: Build's, and the site map's own. */
    private static Browsers browsers() {
        return new Browsers() {
            @Override
            public Browser launch(boolean visible) throws BrowserException {
                PlaywrightInstallation installation = PlaywrightInstallation.find();
                return PlaywrightBrowser.launcher(installation, headless, installation.channel(asked)).launch(visible);
            }

            @Override
            public Browser launchToMap() throws BrowserException {
                PlaywrightInstallation installation = PlaywrightInstallation.find();
                return PlaywrightBrowser.launcher(installation, headless, installation.channel(asked)).launchToMap();
            }
        };
    }

    /** What the tests' JVM is given to find Playwright's driver and browser, and the browser to run in. */
    private static Map<String, String> testEnvironment() {
        try {
            PlaywrightInstallation installation = PlaywrightInstallation.find();
            PlaywrightBrowser.Channel channel = installation.channel(asked);
            return TestEnvironment.forBrowser(installation.environment(),
                    channel == PlaywrightBrowser.Channel.CHROMIUM ? null : channel.name().toLowerCase(Locale.ROOT));
        } catch (BrowserException missing) {
            throw new JTestsException(missing.getMessage());
        }
    }
}
