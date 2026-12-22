package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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

import static org.jtools.jtests.api.ApiBodies.flag;
import static org.jtools.jtests.api.ApiBodies.text;
import static org.jtools.jtests.api.ApiBodies.texts;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jtools.framework.server.Answer;
import org.jtools.framework.server.Http;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.FailureSummary;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.workbench.RunEvidence;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunScheduler;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.TestLibrary;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.TestTransfer;
import org.jtools.jtests.core.workbench.Workbench;

import com.sun.net.httpserver.HttpExchange;

/**
 * The workbench's endpoints: the sites and their logins (taken, never answered), the sites' maps and their analysis,
 * the tests with their Java sources and plans, the suites, the tests and suites exported — a ready-to-run suite written
 * to the exports folder, then downloaded from there — and imported, the runs started, followed and stopped, with their
 * reports and screenshots. A site is named by {@code ?site=} or a body's {@code site}.
 */
final class WorkbenchApi {

    static final String WORKSPACE = WebServer.API + "/workspace";
    static final String SITES = WebServer.API + "/sites";
    static final String SITE_SAVE = WebServer.API + "/sites/save";
    static final String SITE_DELETE = WebServer.API + "/sites/delete";
    static final String LOGIN = WebServer.API + "/sites/login";
    static final String LOGOUT = WebServer.API + "/sites/logout";
    static final String SITE_MAP = WebServer.API + "/sites/map";
    static final String SITE_MAP_ANALYSE = WebServer.API + "/sites/map/analyse";
    static final String SITE_MAP_STOP = WebServer.API + "/sites/map/stop";
    static final String SITE_MAP_NOTES = WebServer.API + "/sites/map/notes";
    static final String TESTS = WebServer.API + "/tests";
    static final String SOURCE = WebServer.API + "/tests/source";
    static final String TEST_DELETE = WebServer.API + "/tests/delete";
    static final String TEST_PLAN = WebServer.API + "/tests/plan";
    static final String TEST_EXPORT = WebServer.API + "/tests/export";
    static final String TEST_EXPORT_RUNNABLE = WebServer.API + "/tests/export/runnable";
    static final String TEST_EXPORT_FILE = WebServer.API + "/tests/export/file";
    static final String TEST_IMPORT_PREVIEW = WebServer.API + "/tests/import/preview";
    static final String TEST_IMPORT = WebServer.API + "/tests/import";
    static final String SUITES = WebServer.API + "/suites";
    static final String SUITE_SAVE = WebServer.API + "/suites/save";
    static final String SUITE_DELETE = WebServer.API + "/suites/delete";
    static final String RUNS = WebServer.API + "/runs";
    static final String RUN = WebServer.API + "/runs/one";
    static final String RUN_START = WebServer.API + "/runs/start";
    static final String RUN_CANCEL = WebServer.API + "/runs/cancel";
    static final String RUN_DELETE = WebServer.API + "/runs/delete";
    static final String RUN_REPORT = WebServer.API + "/runs/report";
    static final String RUN_SCREENSHOT = WebServer.API + "/runs/screenshot";
    static final String RUN_TRACE = WebServer.API + "/runs/trace";
    static final String RUN_TRACE_SHOW = WebServer.API + "/runs/trace/show";

    private WorkbenchApi() {}

    /**
     * Each failed step's evidence beside its result: what it expected, the page's address and title when it failed,
     * what the browser told, its screenshot's name, whether its trace and log were kept and whether it left a trace
     * (RunEvidence); the run's screenshots left are those no step shows.
     */
    private static void withEvidence(Map<String, Object> run, String site, Map<String, RunEvidence.Failure> failures, RunScheduler runs) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> results = (List<Map<String, Object>>) run.get("results");
        for (Map<String, Object> result : results) {
            RunEvidence.Failure failure = failures.get((String) result.get("testClass"));
            if (failure == null || !"failed".equals(result.get("status")) || !Integer.valueOf(failure.step()).equals(result.get("step"))) continue;
            Map<String, Object> evidence = Json.obj();
            evidence.put("expected", runs.expected(site, failure.testClass(), failure.step()));
            evidence.put("pageUrl", failure.pageUrl());
            evidence.put("pageTitle", failure.pageTitle());
            evidence.put("screenshot", failure.screenshot());
            evidence.put("recording", failure.recording().jsonName());
            evidence.put("trace", failure.trace() != null);
            evidence.put("told", failure.told().stream().map(told -> {
                Map<String, Object> line = Json.obj();
                line.put("step", told.step());
                line.put("kind", told.kind());
                line.put("text", told.text());
                return line;
            }).toList());
            result.put("evidence", evidence);
        }
        // the screenshots shown under their step are not shown again below the steps
        @SuppressWarnings("unchecked")
        List<String> screenshots = (List<String>) run.get("screenshots");
        run.put("screenshots", screenshots.stream().filter(name -> failures.values().stream().noneMatch(failure -> name.equals(failure.screenshot()))).toList());
    }

    static void endpoints(WebServer server, JTests application) {
        Workbench workbench = application.workbench();
        Sites sites = workbench.sites();
        TestLibrary library = workbench.library();
        RunScheduler runs = workbench.runs();
        SaidRoutes.on(server).get(WORKSPACE, ex -> Map.of("folder", workbench.workspace().root().toString()))
                .get(SITES, ex -> sites.all().stream().map(site -> site(site, sites)).toList())
                .post(SITE_SAVE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return site(sites.save(text(body, "id"), text(body, "name"), text(body, "url")), sites);
                })
                .post(SITE_DELETE, ex -> {
                    sites.delete(text(ex.jsonObject(), "site"));
                    return Map.of("ok", true);
                })
                .get(SITE_MAP, ex -> siteMap(application, sites.require(ex.query("site", ""))))
                .post(SITE_MAP_ANALYSE, ex -> {
                    Site site = sites.require(text(ex.jsonObject(), "site"));
                    application.analyseSite(site.id());
                    return siteMap(application, site);
                })
                .post(SITE_MAP_STOP, ex -> {
                    Site site = sites.require(text(ex.jsonObject(), "site"));
                    application.siteMaps().stop(site.id());
                    return siteMap(application, site);
                })
                .post(SITE_MAP_NOTES, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    Site site = sites.require(text(body, "site"));
                    application.siteMaps().saveNotes(site, text(body, "notes"));
                    return siteMap(application, site);
                })
                .post(LOGIN, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.giveLogin(text(body, "site"), text(body, "username"), text(body, "password"));
                    return site(sites.require(text(body, "site")), sites);
                })
                .post(LOGOUT, ex -> {
                    String site = text(ex.jsonObject(), "site");
                    sites.forgetLogin(site);
                    return site(sites.require(site), sites);
                })
                .get(TESTS, ex -> library.tests(ex.query("site", "")).stream().map(WorkbenchApi::test).toList())
                .get(SOURCE, ex -> Map.of("name", ex.query("name", ""), "source", library.source(ex.query("site", ""), ex.query("name", ""))))
                .get(TEST_PLAN, ex -> plan(library.plan(ex.query("site", ""), ex.query("name", ""))))
                .post(TEST_PLAN, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return test(application.editTest(text(body, "site"), text(body, "name"), planEdits(body)));
                })
                .post(TEST_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.deleteTest(text(body, "site"), text(body, "name"));
                    return Map.of("ok", true);
                })
                // a download: the file's name in Content-Disposition, for the browser to save it under
                .get(TEST_EXPORT, ex -> {
                    TestTransfer.Export export = workbench.transfer().export(ex.query("site", ""), names(ex.query("tests", "")),
                            names(ex.query("suites", "")), TestTransfer.Format.fromJsonName(ex.query("format", ""))
                                    .orElseThrow(() -> new IllegalArgumentException("format: jtests, maven, gradle or playwright (a ready-to-run suite: POST "
                                            + TEST_EXPORT_RUNNABLE + ")")));
                    return Answer.bytes(export.contentType(), export.bytes())
                            .withHeader("Content-Disposition", "attachment; filename=\"" + export.fileName() + "\"");
                })
                // written to the exports folder, which takes a while: where it is, for the page to say and download it
                .post(TEST_EXPORT_RUNNABLE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    TestTransfer.RunnableExport export = workbench.transfer().exportRunnable(text(body, "site"), texts(body, "tests"), texts(body, "suites"));
                    Map<String, Object> out = Json.obj();
                    out.put("file", export.file().toString());
                    out.put("fileName", export.fileName());
                    out.put("size", export.size());
                    out.put("platform", export.platform().id());
                    return out;
                })
                // hundreds of megabytes, streamed from the disk rather than held in memory: a handler of its own
                .handle(TEST_EXPORT_FILE, ex -> exportedFile(ex, workbench))
                .post(TEST_IMPORT_PREVIEW, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return importReport(workbench.transfer().preview(text(body, "site"), text(body, "file"), importChoices(body)));
                })
                .post(TEST_IMPORT, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return importReport(application.importTests(text(body, "site"), text(body, "file"), importChoices(body)));
                })
                .get(SUITES, ex -> library.suites(ex.query("site", "")).stream().map(WorkbenchApi::suite).toList())
                // {"create": true}: a new suite, refused under a name the site has; else the suite of that name, replaced
                .post(SUITE_SAVE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return suite(flag(body, "create")
                            ? library.createSuite(text(body, "site"), text(body, "name"), text(body, "title"), texts(body, "tests"))
                            : library.saveSuite(text(body, "site"), text(body, "name"), text(body, "title"), texts(body, "tests")));
                })
                .post(SUITE_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    library.deleteSuite(text(body, "site"), text(body, "name"));
                    return Map.of("ok", true);
                })
                .get(RUNS, ex -> runs.list(ex.query("site", "")).stream().map(run -> run(run, false, ex.language())).toList())
                .get(RUN, ex -> {
                    String site = ex.query("site", ""), id = ex.query("id", "");
                    Map<String, Object> run = run(runs.find(site, id), true, ex.language());
                    run.put("screenshots", runs.screenshots(site, id));
                    withEvidence(run, site, runs.failures(site, id), runs);
                    return run;
                })
                // the bug report, to read or save as a .md file beside its screenshots
                .get(RUN_REPORT, ex -> Answer.bytes("text/markdown; charset=utf-8",
                        runs.report(ex.query("site", ""), ex.query("id", "")).getBytes(StandardCharsets.UTF_8)))
                .get(RUN_SCREENSHOT, ex -> Answer.bytes("image/png", runs.screenshot(ex.query("site", ""), ex.query("id", ""), ex.query("name", ""))))
                // a failed test's trace, scrubbed of the login, to open with Playwright's Trace Viewer
                .get(RUN_TRACE, ex -> {
                    String test = ex.query("test", "");
                    return Answer.bytes("application/zip", runs.trace(ex.query("site", ""), ex.query("id", ""), test))
                            .withHeader("Content-Disposition", "attachment; filename=\"" + test + "-trace.zip\"");
                })
                // the viewer is on this computer: a page opened from elsewhere could not reach it
                .post(RUN_TRACE_SHOW, ex -> {
                    if (!ex.fromThisComputer()) throw new JTestsException(Said.of("runs.traceElsewhere"));
                    Map<String, Object> body = ex.jsonObject();
                    return Map.of("url", runs.showTrace(text(body, "site"), text(body, "id"), text(body, "test")).toString());
                })
                .post(RUN_START, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return run(runs.start(text(body, "site"), texts(body, "tests"), text(body, "suite"), flag(body, "watch")).record(), true, ex.language());
                })
                .post(RUN_CANCEL, ex -> {
                    runs.cancel(text(ex.jsonObject(), "id"));
                    return Map.of("ok", true);
                })
                .post(RUN_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    runs.delete(text(body, "site"), text(body, "id"));
                    return Map.of("ok", true);
                });
    }

    /** A ready-to-run suite's file, {@code ?name=}, as a download: refused for a name that is not one of the exports folder's. */
    private static void exportedFile(HttpExchange ex, Workbench workbench) throws IOException {
        // the server closes the exchange once the handler returns
        if (!Http.METHOD_GET.equals(ex.getRequestMethod())) {
            ex.getResponseHeaders().set("Allow", Http.METHOD_GET);
            Http.error(ex, 405, "GET only");
            return;
        }
        Path file;
        try {
            file = workbench.transfer().exportedFile(Http.query(ex, "name"));
        } catch (JTestsException refused) {
            Http.error(ex, 404, refused.getMessage());
            return;
        }
        String type = file.getFileName().toString().endsWith(".zip") ? "application/zip" : "application/gzip";
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + file.getFileName() + "\"");
        ex.sendResponseHeaders(200, Files.size(file));
        try (OutputStream out = ex.getResponseBody()) {
            Files.copy(file, out);
        }
    }

    /** A site, with whether its login was given this session — never the login. */
    static Map<String, Object> site(Site site, Sites sites) {
        Map<String, Object> out = Json.obj();
        out.put("id", site.id());
        out.put("name", site.name());
        out.put("url", site.url());
        out.put("loginSet", sites.hasLogin(site.id()));
        out.put("variantsMaySend", site.variantsMaySend());
        return out;
    }

    /** A site's map: its file as it is, how many pages it knows and when it was analysed, and its analysis under way or last. */
    static Map<String, Object> siteMap(JTests application, Site site) {
        SiteMaps maps = application.siteMaps();
        SiteMap map = maps.read(site.id());
        SiteMaps.Analysis analysis = maps.analysis(site.id());
        Map<String, Object> out = Json.obj();
        out.put("site", site.id());
        out.put("pages", map.pages().size());
        out.put("analysedAt", map.analysedAt());
        out.put("notes", map.notes());
        out.put("markdown", maps.markdown(site.id()));
        out.put("file", application.workbench().workspace().siteMapFile(site.id()).toString());
        out.put("running", analysis.running());
        out.put("found", analysis.pagesFound());
        out.put("at", analysis.at());
        out.put("naming", analysis.naming());
        out.put("summary", map.summary());
        out.put("describedBy", map.describedBy());
        out.put("complete", map.complete());
        out.put("note", maps.lastNote(site.id()));
        out.put("needsLogin", analysis.needsLogin());
        return out;
    }

    static Map<String, Object> test(SavedTest test) {
        Map<String, Object> out = Json.obj();
        out.put("name", test.name());
        out.put("request", test.request());
        out.put("created", test.created());
        out.put("checks", test.checks());
        out.put("writtenByHand", test.writtenByHand());
        out.put("lastStatus", test.lastStatus());
        out.put("lastRunAt", test.lastRunAt());
        out.put("hasPlan", test.hasPlan());
        out.put("editedByHand", test.editedByHand());
        out.put("demoable", test.demoable());
        out.put("suites", test.suites());
        return out;
    }

    /** A test's plan, as the page edits it: its steps numbered after opening the site and the login, each with its expected result. */
    static Map<String, Object> plan(TestPlan plan) {
        Map<String, Object> out = Json.obj();
        out.put("hasLogin", plan.hasLogin());
        out.put("loginByHand", plan.loginByHand());
        out.put("url", plan.url().toString());
        out.put("loginStep", TestPlan.LOGIN_STEP);
        out.put("firstStepNumber", plan.firstStepNumber());
        List<Map<String, Object>> steps = new ArrayList<>();
        for (int i = 0; i < plan.steps().size(); i++) steps.add(ApiSteps.planStep(plan.steps().get(i), plan.firstStepNumber() + i));
        out.put("steps", steps);
        return out;
    }

    static Map<String, Object> suite(TestSuite suite) {
        Map<String, Object> out = Json.obj();
        out.put("name", suite.name());
        out.put("title", suite.title());
        out.put("tests", suite.tests());
        return out;
    }

    /** Names given in a query as {@code A,B}: class names hold no comma. */
    static List<String> names(String query) {
        return Arrays.stream(query.split(",")).map(String::strip).filter(name -> !name.isEmpty()).toList();
    }

    /** The user's choices for an import: {@code replace} the site's tests and suites of the same name; {@code trustHandWritten}. */
    static TestTransfer.Choices importChoices(Map<String, Object> body) {
        return new TestTransfer.Choices(flag(body, "replace"), flag(body, "trustHandWritten"));
    }

    /** What an import does, or did, test by test and suite by suite, with what the file says of itself. */
    static Map<String, Object> importReport(TestTransfer.ImportReport report) {
        Map<String, Object> out = Json.obj();
        out.put("fromSite", report.fromSite());
        out.put("fromUrl", report.fromUrl());
        out.put("jtests", report.jtests());
        out.put("exportedAt", report.exportedAt());
        out.put("handWritten", report.handWritten());
        out.put("tests", report.tests().stream().map(test -> {
            Map<String, Object> one = Json.obj();
            one.put("name", test.name());
            one.put("request", test.request());
            one.put("handWritten", test.handWritten());
            one.put("note", test.note());
            one.put("exists", test.exists());
            one.put("action", test.action().jsonName());
            one.put("reason", test.reason());
            return one;
        }).toList());
        out.put("suites", report.suites().stream().map(suite -> {
            Map<String, Object> one = Json.obj();
            one.put("name", suite.name());
            one.put("title", suite.title());
            one.put("tests", suite.tests());
            one.put("exists", suite.exists());
            one.put("action", suite.action().jsonName());
            one.put("reason", suite.reason());
            return one;
        }).toList());
        return out;
    }

    /** A plan's steps as the user edited them: {@code steps: [{from, caption, expected}]}, in their new order. */
    static List<PlanEdit> planEdits(Map<String, Object> body) {
        List<PlanEdit> edits = new ArrayList<>();
        if (body.get("steps") instanceof List<?> steps) {
            for (Object step : steps) {
                if (!(step instanceof Map<?, ?> one) || !(one.get("from") instanceof Number from)) {
                    throw new IllegalArgumentException("steps: [{from, caption, expected}]");
                }
                edits.add(new PlanEdit(from.intValue(), one.get("caption") instanceof String caption ? caption : "",
                        Boolean.TRUE.equals(one.get("expected"))));
            }
        }
        return edits;
    }

    /** A run, with its results and output only in {@code detail}: a list of runs shows their summaries. */
    static Map<String, Object> run(RunRecord run, boolean detail, Locale language) {
        Map<String, Object> out = Json.obj();
        out.put("id", run.id());
        out.put("site", run.siteId());
        out.put("title", run.title());
        out.put("browser", run.browser());
        out.put("classes", run.classes());
        out.put("status", run.status().jsonName());
        out.put("startedAt", run.startedAt());
        out.put("endedAt", run.endedAt());
        out.put("running", run.running());
        out.put("error", run.error().in(language));
        out.put("passed", run.passed());
        out.put("failed", run.failed());
        out.put("skipped", run.skipped());
        if (detail) {
            out.put("results", run.results().stream().map(result -> {
                Map<String, Object> one = Json.obj();
                one.put("testClass", result.testClass());
                one.put("step", JUnitTestWriter.stepNumber(result.testMethod()));
                one.put("displayName", result.displayName());
                one.put("status", result.outcome().jsonName());
                one.put("durationMs", result.durationMs());
                one.put("message", result.message());
                one.put("summary", result.message() == null ? null : FailureSummary.what(result.message()));
                one.put("waitingFor", result.message() == null ? null : FailureSummary.waitingFor(result.message()));
                one.put("trace", result.trace());
                return one;
            }).toList());
            out.put("output", run.output());
        }
        return out;
    }
}
