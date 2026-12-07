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

import java.util.Map;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.workbench.RunRecord;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestSuite;
import org.jtools.jtests.core.workbench.Workbench;

/**
 * The workbench's endpoints: the sites and their logins (taken, never answered), the tests and suites with their Java
 * sources, the runs started, followed and stopped. A site is named by {@code ?site=} or a body's {@code site}.
 */
final class WorkbenchApi {

    static final String WORKSPACE = WebServer.API + "/workspace";
    static final String SITES = WebServer.API + "/sites";
    static final String SITE_SAVE = WebServer.API + "/sites/save";
    static final String SITE_DELETE = WebServer.API + "/sites/delete";
    static final String LOGIN = WebServer.API + "/sites/login";
    static final String LOGOUT = WebServer.API + "/sites/logout";
    static final String TESTS = WebServer.API + "/tests";
    static final String SOURCE = WebServer.API + "/tests/source";
    static final String TEST_DELETE = WebServer.API + "/tests/delete";
    static final String SUITES = WebServer.API + "/suites";
    static final String SUITE_SAVE = WebServer.API + "/suites/save";
    static final String SUITE_DELETE = WebServer.API + "/suites/delete";
    static final String RUNS = WebServer.API + "/runs";
    static final String RUN = WebServer.API + "/runs/one";
    static final String RUN_START = WebServer.API + "/runs/start";
    static final String RUN_CANCEL = WebServer.API + "/runs/cancel";

    private WorkbenchApi() {}

    static void endpoints(WebServer server, Workbench workbench) {
        server.get(WORKSPACE, ex -> Map.of("folder", workbench.workspace().root().toString()))
                .get(SITES, ex -> workbench.sites().stream().map(site -> site(site, workbench)).toList())
                .post(SITE_SAVE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return site(workbench.saveSite(text(body, "id"), text(body, "name"), text(body, "url")), workbench);
                })
                .post(SITE_DELETE, ex -> {
                    workbench.deleteSite(text(ex.jsonObject(), "site"));
                    return Map.of("ok", true);
                })
                .post(LOGIN, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    workbench.setLogin(text(body, "site"), text(body, "username"), text(body, "password"));
                    return site(workbench.requireSite(text(body, "site")), workbench);
                })
                .post(LOGOUT, ex -> {
                    String site = text(ex.jsonObject(), "site");
                    workbench.forgetLogin(site);
                    return site(workbench.requireSite(site), workbench);
                })
                .get(TESTS, ex -> workbench.tests(ex.query("site", "")).stream().map(WorkbenchApi::test).toList())
                .get(SOURCE, ex -> Map.of("name", ex.query("name", ""), "source", workbench.source(ex.query("site", ""), ex.query("name", ""))))
                .post(TEST_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    workbench.deleteTest(text(body, "site"), text(body, "name"));
                    return Map.of("ok", true);
                })
                .get(SUITES, ex -> workbench.suites(ex.query("site", "")).stream().map(WorkbenchApi::suite).toList())
                .post(SUITE_SAVE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return suite(workbench.saveSuite(text(body, "site"), text(body, "name"), text(body, "title"), texts(body, "tests")));
                })
                .post(SUITE_DELETE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    workbench.deleteSuite(text(body, "site"), text(body, "name"));
                    return Map.of("ok", true);
                })
                .get(RUNS, ex -> workbench.runs(ex.query("site", "")).stream().map(run -> run(run, false)).toList())
                .get(RUN, ex -> run(workbench.findRun(ex.query("site", ""), ex.query("id", "")), true))
                .post(RUN_START, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return run(workbench.startRun(text(body, "site"), texts(body, "tests"), text(body, "suite"), flag(body, "watch")).record(), true);
                })
                .post(RUN_CANCEL, ex -> {
                    workbench.cancelRun(text(ex.jsonObject(), "id"));
                    return Map.of("ok", true);
                });
    }

    /** A site, with whether its login was given this session — never the login. */
    static Map<String, Object> site(Site site, Workbench workbench) {
        Map<String, Object> out = Json.obj();
        out.put("id", site.id());
        out.put("name", site.name());
        out.put("url", site.url());
        out.put("loginSet", workbench.hasLogin(site.id()));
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
        return out;
    }

    static Map<String, Object> suite(TestSuite suite) {
        Map<String, Object> out = Json.obj();
        out.put("name", suite.name());
        out.put("title", suite.title());
        out.put("tests", suite.tests());
        return out;
    }

    /** A run, with its results and output only in {@code detail}: a list of runs shows their summaries. */
    static Map<String, Object> run(RunRecord run, boolean detail) {
        Map<String, Object> out = Json.obj();
        out.put("id", run.id());
        out.put("site", run.siteId());
        out.put("title", run.title());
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
