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

import java.io.Console;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.LoginMissingException;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.port.TestExecutor.TestOutcome;
import org.jtools.jtests.core.script.TestEnvironment;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunStatus;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workspace;

/**
 * The program's commands, run from a terminal without its page: a saved test or suite run ({@code run}), a test's
 * demo played in a browser window ({@code demo}), a demo filmed into a movie ({@code movie}). Each does what the page's
 * button does, through the same {@link JTests}, then ends with an exit status a script can read.
 */
final class Commands {

    /** The first argument that makes a command of the command line; any other starts the program and its page. */
    static final List<String> NAMES = List.of("run", "demo", "movie");

    static final int OK = 0;
    /** A run that did not pass (a test failed or not run), a demo stopped at a step, a movie not written or not copied. */
    static final int FAILED = 1;
    /** The command line is wrong. */
    static final int USAGE = 2;
    /** It could not run: no such site or test, no login, no browser. */
    static final int CANNOT_RUN = 3;

    private static final Duration POLL = Duration.ofMillis(300);

    static final String USAGE_TEXT = """
            Usage: jtests run SITE TEST|SUITE... [--watch] [options]
                   jtests demo SITE TEST [--pause SECONDS] [options]
                   jtests movie SITE TEST [--format gif|mp4|webm] [--out FILE] [--pause SECONDS] [--headless] [options]

              run     runs saved tests, or a suite, of the site; --watch shows the browser, slowed down
              demo    plays a test's demo in a browser window, a pause before each step (default 2 s)
              movie   films a test's demo and writes the movie into the exports folder (default: GIF; MP4 and WebM
                      need FFmpeg), then copies it to --out when given

              SITE is a site's name or id, as the Sites view shows it; TEST a test's name.
              options: --workspace DIR (default ~/.jtests/workspace), --browser chrome|msedge|chromium
              A site's login is read from JTESTS_USERNAME and JTESTS_PASSWORD, as a ready-to-run suite reads it;
              without them, it is asked in the terminal when a test logs in. It is never kept.
              Exit status: 0 passed or done, 1 a test failed or the demo stopped, 2 a wrong command line, 3 it could not run.
            """;

    /** The usage asked for, by --help after a command's name. */
    static final class Help extends RuntimeException {
        Help() {
            super(null, null, false, false);
        }
    }

    /** What the command line asks for. */
    record Asked(String command, String site, List<String> names, boolean watch, boolean headless, Duration pause,
                 MovieFormat format, Path out, Path workspace, String browser) {}

    private final PrintStream out;
    private final Map<String, String> environment;
    private final Console console;

    Commands(PrintStream out, Map<String, String> environment, Console console) {
        this.out = out;
        this.environment = environment;
        this.console = console;
    }

    /**
     * The command line read: refused with a {@link IllegalArgumentException} that says what is wrong. Options may come
     * anywhere after the command's name.
     */
    static Asked read(String[] args) {
        String command = args[0].toLowerCase(Locale.ROOT);
        List<String> operands = new ArrayList<>();
        boolean watch = false, headless = false;
        Duration pause = JTests.DEFAULT_PLAY_PAUSE;
        MovieFormat format = MovieFormat.GIF;
        Path out = null, workspace = Path.of(System.getProperty("user.home"), ".jtests", "workspace");
        String browser = null;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--help", "-h" -> throw new Help();
                case "--watch" -> watch = true;
                case "--headless" -> headless = true;
                case "--pause" -> pause = seconds(value(args, ++i, arg));
                case "--format" -> format = format(value(args, ++i, arg));
                case "--out" -> out = Path.of(value(args, ++i, arg));
                case "--workspace" -> workspace = Path.of(value(args, ++i, arg));
                case "--browser" -> browser = value(args, ++i, arg);
                default -> {
                    if (arg.startsWith("--")) throw new IllegalArgumentException("Unknown option " + arg + ".");
                    operands.add(arg);
                }
            }
        }
        if (operands.size() < 2) throw new IllegalArgumentException("Name the site, then the " + (command.equals("run") ? "tests or the suite." : "test."));
        if (!command.equals("run") && operands.size() > 2) throw new IllegalArgumentException("A " + command + " is of one test.");
        if (watch && !command.equals("run")) throw new IllegalArgumentException("--watch is for a run: a demo is always shown.");
        if (headless && command.equals("demo")) throw new IllegalArgumentException("A demo is played in a window: --headless is for a run or a movie.");
        if (command.equals("movie") == false && (out != null || format != MovieFormat.GIF)) {
            throw new IllegalArgumentException("--format and --out are for a movie.");
        }
        return new Asked(command, operands.getFirst(), List.copyOf(operands.subList(1, operands.size())), watch, headless, pause, format, out, workspace,
                browser);
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value.");
        return args[i];
    }

    private static Duration seconds(String said) {
        try {
            double seconds = Double.parseDouble(said);
            if (seconds < 0 || seconds > 60) throw new IllegalArgumentException("--pause is between 0 and 60 seconds.");
            return Duration.ofMillis(Math.round(seconds * 1000));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("--pause takes seconds: " + said + ".");
        }
    }

    private static MovieFormat format(String said) {
        return Arrays.stream(MovieFormat.values()).filter(format -> format.name().equalsIgnoreCase(said)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("--format is gif, mp4 or webm."));
    }

    /** Runs what was asked with that program, telling it on {@code out}: the exit status. */
    int run(Asked asked, JTests application) {
        try {
            Site site = site(application, asked.site());
            return switch (asked.command()) {
                case "run" -> runTests(application, site, asked);
                case "demo" -> demo(application, site, asked.names().getFirst(), asked.pause(), null, null);
                default -> demo(application, site, asked.names().getFirst(), asked.pause(), asked.format(), asked.out());
            };
        } catch (JTestsException refused) {
            out.println(refused.getMessage());
            return CANNOT_RUN;
        }
    }

    /** The site by its id, or by its name, its case aside. */
    static Site site(JTests application, String said) {
        List<Site> sites = application.workbench().sites().all();
        return sites.stream().filter(site -> site.id().equals(said)).findFirst()
                .or(() -> sites.stream().filter(site -> site.name().equalsIgnoreCase(said)).findFirst())
                .orElseThrow(() -> new JTestsException("No site " + said + " in this workspace: "
                        + (sites.isEmpty() ? "it has none." : "its sites are " + String.join(", ", sites.stream().map(Site::name).toList()) + ".")));
    }

    private int runTests(JTests application, Site site, Asked asked) {
        Workspace workspace = application.workbench().workspace();
        boolean suite = asked.names().size() == 1 && workspace.suiteNames(site.id()).contains(asked.names().getFirst());
        List<String> tests = suite ? workspace.suite(site.id(), asked.names().getFirst()).tests() : asked.names();
        for (String test : tests) {
            if (!workspace.hasClass(site.id(), test)) throw new JTestsException("The site " + site.name() + " has no test or suite " + test + ".");
        }
        if (tests.stream().anyMatch(test -> TestEnvironment.readsLogin(workspace.source(site.id(), test)))) giveLogin(application, site);
        String runId = suite ? application.workbench().runs().start(site.id(), List.of(), asked.names().getFirst(), asked.watch()).id()
                : application.workbench().runs().start(site.id(), asked.names(), null, asked.watch()).id();
        out.println("Running " + String.join(", ", asked.names()) + " on " + site.name() + " (" + site.url() + ")…");
        RunRecord record = waitFor(() -> application.workbench().runs().find(site.id(), runId), run -> run.status() != RunStatus.RUNNING);
        for (String test : record.testClasses()) {
            out.println("  " + record.outcomeOf(test).map(Commands::said).orElse("not run") + "  " + test);
        }
        if (!record.error().isEmpty()) out.println(record.error().english());
        out.println(record.status().jsonName() + ": " + record.passed() + " passed, " + record.failed() + " failed, " + record.skipped() + " not run; report: "
                + workspace.runFolder(site.id(), runId));
        return record.status() == RunStatus.PASSED ? OK : record.status() == RunStatus.ERROR ? CANNOT_RUN : FAILED;
    }

    private static String said(TestOutcome outcome) {
        return outcome.jsonName();
    }

    /** A demo played to its end, {@code pause} before each step; filmed into a movie when {@code format} is one. */
    private int demo(JTests application, Site site, String test, Duration pause, MovieFormat format, Path copy) {
        application.chooseTest(site.id(), test);
        BuildState started;
        try {
            started = application.startDemo(pause, format);
        } catch (LoginMissingException missing) {
            giveLogin(application, site);
            started = application.startDemo(pause, format);
        }
        out.println((format == null ? "Playing the demo of " : "Filming the demo of ") + test + " on " + site.name() + "…");
        BuildState ended = started.demo() == null || started.demo().over() ? started
                : waitFor(saidOnce(application::state), state -> state.demo() == null || state.demo().over() || state.demo().failure() != null);
        boolean stopped = ended.demo() != null && ended.demo().failure() != null;
        if (stopped) out.println("The demo stopped at a step: " + ended.demo().failure().english());
        if (format != null) {
            // a demo stopped at a step is filmed to that step: its movie is written once the demo ends
            if (stopped) application.stopDemo();
            BuildState written = waitFor(application::state, state -> state.movie() == null
                    || state.movie().status() == BuildState.MovieState.Status.WRITTEN || state.movie().status() == BuildState.MovieState.Status.FAILED);
            BuildState.MovieState movie = written.movie();
            if (movie == null || movie.status() == BuildState.MovieState.Status.FAILED) {
                out.println("The movie was not written" + (movie == null || movie.failure() == null ? "." : ": " + movie.failure().english()));
                return FAILED;
            }
            Path file = application.movieFile(movie.fileName());
            out.println("Movie written: " + file + (movie.cut() ? " (cut: the demo lasted longer than a movie keeps)" : ""));
            if (copy != null) {
                try {
                    Path target = Files.isDirectory(copy) ? copy.resolve(file.getFileName()) : copy;
                    Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
                    out.println("Copied to " + target.toAbsolutePath());
                } catch (IOException failed) {
                    out.println("It could not be copied to " + copy + ": " + failed.getMessage());
                    return FAILED;
                }
            }
        } else if (!stopped) {
            out.println("The demo is over.");
        }
        return stopped ? FAILED : OK;
    }

    /**
     * The site's login for this session: JTESTS_USERNAME and JTESTS_PASSWORD, else asked in the terminal, the password
     * unseen; refused when neither is there. Never kept, nor shown.
     */
    private void giveLogin(JTests application, Site site) {
        if (application.workbench().sites().hasLogin(site.id())) return;
        String username = environment.get(TestEnvironment.USERNAME), password = environment.get(TestEnvironment.PASSWORD);
        if (username == null || password == null) {
            if (console == null) {
                throw new JTestsException("This test logs in: set " + TestEnvironment.USERNAME + " and " + TestEnvironment.PASSWORD + " to the login of "
                        + site.name() + ".");
            }
            username = console.readLine("Login of %s — username: ", site.name());
            char[] typed = console.readPassword("Password: ");
            if (username == null || typed == null) throw new JTestsException("No login given.");
            password = new String(typed);
            Arrays.fill(typed, ' ');
        }
        application.giveLogin(site.id(), username, password);
    }

    /** The state asked, and why the demo waits printed once as it begins to: the site takes no login for now. */
    private Supplier<BuildState> saidOnce(Supplier<BuildState> current) {
        Said[] told = {null};
        return () -> {
            BuildState now = current.get();
            Said waiting = now.demo() == null ? null : now.demo().waiting();
            if (waiting != null && waiting != told[0]) out.println(waiting.english());
            told[0] = waiting;
            return now;
        };
    }

    /** What {@code current} gives once {@code done} says so, asked every few hundred milliseconds. */
    private static <T> T waitFor(Supplier<T> current, Predicate<T> done) {
        while (true) {
            T now = current.get();
            if (done.test(now)) return now;
            try {
                Thread.sleep(POLL);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new JTestsException("Stopped.");
            }
        }
    }

    /** The command's name, as the usage says it, or empty when the command line starts the program. */
    static Optional<String> named(String[] args) {
        return args.length > 0 && NAMES.contains(args[0].toLowerCase(Locale.ROOT)) ? Optional.of(args[0].toLowerCase(Locale.ROOT)) : Optional.empty();
    }
}
