package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.port.TestExecutor;

/**
 * Compiles saved tests with the runtime's own javac, against this program's classpath — Playwright and JUnit are in
 * it —, and runs them in a JVM of their own on that same classpath, {@link JUnitChildRunner} its main class: a test
 * that hangs or exits cannot take the program with it, and a cancelled run is killed with what it started.
 * The child is not given the language model's key: its environment loses every ANTHROPIC_ variable.
 */
public final class JUnitTestExecutor implements TestExecutor {

    /** The longest a run may take before it is stopped. */
    static final long RUN_TIMEOUT_MINUTES = 30;
    /** How long the output is still read once the run's JVM has ended. */
    static final java.time.Duration OUTPUT_DRAIN = java.time.Duration.ofSeconds(10);
    private static final Logger LOG = Logger.getLogger(JUnitTestExecutor.class.getName());
    private static final String JAVA = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("windows") ? "java.exe" : "java";

    /** The classpath of this program, each entry absolute: the child runs elsewhere. */
    private final String classpath = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
            .filter(entry -> !entry.isBlank()).map(entry -> Path.of(entry).toAbsolutePath().toString())
            .collect(Collectors.joining(File.pathSeparator));

    @Override
    public void compile(Path sources, List<String> classNames, Path classes) throws TestExecutionException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) throw new TestExecutionException("This Java runtime has no compiler (jdk.compiler): the tests cannot be compiled.");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, Locale.ENGLISH, StandardCharsets.UTF_8)) {
            Files.createDirectories(classes);
            Iterable<? extends JavaFileObject> units = files.getJavaFileObjectsFromPaths(
                    classNames.stream().map(name -> sources.resolve(name + ".java")).toList());
            List<String> options = List.of("-classpath", classpath, "-sourcepath", sources.toString(), "-d", classes.toString(),
                    "-encoding", "UTF-8", "-proc:none", "-implicit:class", "-Xlint:none", "-nowarn");
            StringWriter javacOutput = new StringWriter();
            boolean compiled = javac.getTask(javacOutput, files, diagnostics, options, null, units).call();
            if (!compiled) {
                throw new TestExecutionException(diagnostics.getDiagnostics().stream()
                        .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                        .map(JUnitTestExecutor::describe).limit(20).collect(Collectors.joining("\n")));
            }
        } catch (IOException failed) {
            throw new TestExecutionException("The tests could not be compiled: " + failed.getMessage());
        }
    }

    @Override
    public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) throws TestExecutionException {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", JAVA).toString(),
                "-cp", classes.toAbsolutePath() + File.pathSeparator + classpath, JUnitChildRunner.class.getName()));
        command.addAll(classNames);
        ProcessBuilder builder = new ProcessBuilder(command).directory(classes.toFile()).redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("ANTHROPIC_"));
        builder.environment().putAll(environment);
        Process process;
        try {
            process = builder.start();
        } catch (IOException failed) {
            throw new TestExecutionException("The tests' Java could not be started: " + failed.getMessage());
        }
        LOG.info(() -> "run started: " + String.join(", ", classNames));
        Thread reader = Thread.ofVirtual().name("jtests-run-output").start(() -> read(process, listener));
        return new Execution() {
            @Override
            public boolean await() throws InterruptedException {
                boolean ended = process.waitFor(RUN_TIMEOUT_MINUTES, TimeUnit.MINUTES);
                if (!ended) {
                    listener.output("The run took more than " + RUN_TIMEOUT_MINUTES + " minutes: stopped.");
                    cancel();
                }
                // a process the tests left behind may hold the output open: the run's end does not wait for it
                reader.join(OUTPUT_DRAIN);
                return ended && process.exitValue() == 0;
            }

            @Override
            public void cancel() {
                // Node.js and the browser first: killed with the JVM alone, they would outlive it
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        };
    }

    /** The child's output, line by line: its reports to the listener as results, the rest as output. */
    private static void read(Process process, Listener listener) {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = lines.readLine()) != null) {
                try {
                    report(line, listener);
                } catch (RuntimeException unreadable) {
                    // one line read wrong must not stop the reading: the child would block on a full pipe
                    listener.output(line);
                }
            }
        } catch (IOException broken) {
            listener.output("The run's output could not be read: " + broken.getMessage());
        }
    }

    /** One line of the child's: a report to the listener as a result, anything else as output. */
    private static void report(String line, Listener listener) {
        if (!line.startsWith(JUnitChildRunner.PREFIX)) {
            listener.output(line);
        } else if (Json.parse(line.substring(JUnitChildRunner.PREFIX.length())) instanceof Map<?, ?> event) {
            String testClass = String.valueOf(event.get("testClass")), name = String.valueOf(event.get("displayName"));
            if ("started".equals(event.get("event"))) {
                listener.testStarted(testClass, name);
            } else {
                String method = event.get("testMethod") instanceof String m ? m : "";
                listener.testFinished(new TestResult(testClass, method, name, TestOutcome.valueOf(String.valueOf(event.get("status"))),
                        event.get("durationMs") instanceof Number ms ? ms.longValue() : 0,
                        (String) event.get("message"), (String) event.get("trace")));
            }
        }
    }

    private static String describe(Diagnostic<? extends JavaFileObject> diagnostic) {
        String file = diagnostic.getSource() == null ? "" : Path.of(diagnostic.getSource().toUri()).getFileName() + ":" + diagnostic.getLineNumber() + ": ";
        return file + diagnostic.getMessage(Locale.ENGLISH);
    }
}
