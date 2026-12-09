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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.framework.server.Answer;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.workbench.PlanEdit;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.RunScheduler;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.TestLibrary;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.Workbench;

/**
 * The workbench's endpoints: the sites and their logins (taken, never answered), the sites' maps and their analysis,
 * the tests with their Java sources and plans, the suites, the runs started, followed and stopped, with their reports and screenshots. A site is named
 * by {@code ?site=} or a body's {@code site}.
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
    static final String SUITES = WebServer.API + "/suites";
    static final String SUITE_SAVE = WebServer.API + "/suites/save";
    static final String SUITE_DELETE = WebServer.API + "/suites/delete";
    static final String RUNS = WebServer.API + "/runs";
    static final String RUN = WebServer.API + "/runs/one";
    static final String RUN_START = WebServer.API + "/runs/start";
    static final String RUN_CANCEL = WebServer.API + "/runs/cancel";
    static final String RUN_REPORT = WebServer.API + "/runs/report";
    static final String RUN_SCREENSHOT = WebServer.API + "/runs/screenshot";

    private WorkbenchApi() {}

    static void endpoints(WebServer server, JTests application) {
        Workbench workbench = application.workbench();
        Sites sites = workbench.sites();
        TestLibrary library = workbench.library();
        RunScheduler runs = workbench.runs();
        server.get(WORKSPACE, ex -> Map.of("folder", workbench.workspace().root().toString()))
                .get(SITES, ex -> {
                    application.servedOn(ex.getLocalAddress().getPort());
                    return sites.all().stream().map(site -> site(site, sites)).toList();
                })
                .post(SITE_SAVE, ex -> {
                    application.servedOn(ex.getLocalAddress().getPort());
                    Map<String, Object> body = ex.jsonObject();
                    application.refuseItself(text(body, "url"));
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
                .get(SUITES, ex -> library.suites(ex.query("site", "")).stream().map(WorkbenchApi::suite).toList())
                .post(SUITE_SAVE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return suite(library.saveSuite(text(body, "site"), text(body, "name"), text(body, "title"), texts(body, "tests")));
                })
                .post(SUITE_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    library.deleteSuite(text(body, "site"), text(body, "name"));
                    return Map.of("ok", true);
                })
                .get(RUNS, ex -> runs.list(ex.query("site", "")).stream().map(run -> run(run, false)).toList())
                .get(RUN, ex -> {
                    String site = ex.query("site", ""), id = ex.query("id", "");
                    Map<String, Object> run = run(runs.find(site, id), true);
                    run.put("screenshots", runs.screenshots(site, id));
                    return run;
                })
                // the bug report, to read or save as a .md file beside its screenshots
                .get(RUN_REPORT, ex -> Answer.bytes("text/markdown; charset=utf-8",
                        runs.report(ex.query("site", ""), ex.query("id", "")).getBytes(StandardCharsets.UTF_8)))
                .get(RUN_SCREENSHOT, ex -> Answer.bytes("image/png", runs.screenshot(ex.query("site", ""), ex.query("id", ""), ex.query("name", ""))))
                .post(RUN_START, ex -> {
                    application.servedOn(ex.getLocalAddress().getPort());
                    Map<String, Object> body = ex.jsonObject();
                    application.refuseItself(sites.require(text(body, "site")).url());
                    return run(runs.start(text(body, "site"), texts(body, "tests"), text(body, "suite"), flag(body, "watch")).record(), true);
                })
                .post(RUN_CANCEL, ex -> {
                    runs.cancel(text(ex.jsonObject(), "id"));
                    return Map.of("ok", true);
                });
    }

    /** A site, with whether its login was given this session — never the login. */
    static Map<String, Object> site(Site site, Sites sites) {
        Map<String, Object> out = Json.obj();
        out.put("id", site.id());
        out.put("name", site.name());
        out.put("url", site.url());
        out.put("loginSet", sites.hasLogin(site.id()));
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
        // how the last analysis ended: told by the analysis this session, else by the map's file
        out.put("note", analysis.running() || !analysis.note().isEmpty() ? analysis.note() : map.stoppedShort());
        return out;
    }

    static Map<String, Object> test(SavedTest test) {
        Map<String, Object> out = Json.obj();
        out.put("name", test.name());
        out.put("request", test.request());
        out.put("created", test.created());
        out.put("checks", test.checks());
        out.put("byHand", test.byHand());
        out.put("lastStatus", test.lastStatus());
        out.put("lastRunAt", test.lastRunAt());
        out.put("hasPlan", test.hasPlan());
        out.put("editedByHand", test.editedByHand());
        return out;
    }

    /** A test's plan, as the page edits it: its steps numbered after opening the site and the login, each with its expected result. */
    static Map<String, Object> plan(TestPlan plan) {
        Map<String, Object> out = Json.obj();
        out.put("hasLogin", plan.hasLogin());
        out.put("loginByHand", plan.loggedInByHand());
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
    static Map<String, Object> run(RunRecord run, boolean detail) {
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
        out.put("error", run.error());
        out.put("passed", run.passed());
        out.put("failed", run.failed());
        out.put("skipped", run.skipped());
        if (detail) {
            out.put("results", run.results().stream().map(result -> {
                Map<String, Object> one = Json.obj();
                one.put("testClass", result.testClass());
                one.put("step", PlaywrightTestWriter.stepNumber(result.testMethod()));
                one.put("displayName", result.displayName());
                one.put("status", result.outcome().jsonName());
                one.put("durationMs", result.durationMs());
                one.put("message", result.message());
                one.put("trace", result.trace());
                return one;
            }).toList());
            out.put("output", run.output());
        }
        return out;
    }
}
