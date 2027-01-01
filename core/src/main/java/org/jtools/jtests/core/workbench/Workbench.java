package org.jtools.jtests.core.workbench;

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

import java.util.Map;
import java.util.function.Supplier;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.OwnAddress;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.port.TraceViewer;

/**
 * The user's work on their sites, in one {@link Workspace}: the {@link Sites} and their logins, the {@link TestLibrary}
 * of tests and suites, the {@link RunScheduler} that runs them, and the {@link TestTransfer} that exports and imports
 * them. They share one lock, so that a site, a test or a suite is never changed under a check another makes, and one
 * {@link OwnAddress}, so that no site is saved nor run that is JTests itself. How tests compile and run is the {@link TestExecutor}'s.
 */
public final class Workbench {

    private final Workspace workspace;
    private final OwnAddress ownAddress = new OwnAddress();
    private final Sites sites;
    private final TestLibrary library;
    private final RunScheduler runs;
    private final TestTransfer transfer;

    /**
     * {@code browserEnvironment}: what the tests' JVM needs to run Playwright — its Node.js, its browsers, or the
     * installed browser's channel. {@code runnableParts}: what a ready-to-run suite carries from this JTests — its
     * runtime, Node.js, jar and their licences —, found when one is made; refused with why when they are not there.
     */
    public Workbench(Workspace workspace, TestExecutor executor, Supplier<Map<String, String>> browserEnvironment,
                     Supplier<RunnableParts> runnableParts) {
        Object lock = new Object();
        this.workspace = workspace;
        this.sites = new Sites(workspace, ownAddress, lock);
        this.library = new TestLibrary(workspace, executor, sites, lock);
        this.runs = new RunScheduler(workspace, executor, sites, library, browserEnvironment, ownAddress, lock);
        this.transfer = new TestTransfer(workspace, sites, library, executor, runnableParts, lock);
    }

    /** A workbench that makes no ready-to-run suite: one used from its classes, with no jar nor runtime to carry. */
    public Workbench(Workspace workspace, TestExecutor executor, Supplier<Map<String, String>> browserEnvironment) {
        this(workspace, executor, browserEnvironment, () -> {
            throw new JTestsException(Said.of("transfer.noRunnable"));
        });
    }

    public Workspace workspace() { return workspace; }

    /** This program's own address: what no site may be, nor Build, a demo or a site's map act on. */
    public OwnAddress ownAddress() { return ownAddress; }

    public Sites sites() { return sites; }

    public TestLibrary library() { return library; }

    public RunScheduler runs() { return runs; }

    /** The tests and suites exported — a JTests file, a Maven or Gradle project, a ready-to-run suite — and a JTests file imported. */
    public TestTransfer transfer() { return transfer; }

    /** Playwright's Trace Viewer, where a failed test's trace is shown: the program's (none until it is given). */
    public void useTraceViewer(TraceViewer viewer) { runs.useTraceViewer(viewer); }

    /** The program's end: a run under way is stopped, the trace viewer closed. */
    public void close() { runs.close(); }
}
