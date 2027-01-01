package org.jtools.jtests.api;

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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

import org.jtools.framework.server.Answer;
import org.jtools.framework.server.Exchange;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.proposal.ProposedTests;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.workbench.Site;

/**
 * The routes of the tests proposed from a site's map: read, built, stopped, and what the site is for asked of the
 * model. Each answers the site's proposals, its sentences in the page's language.
 */
final class ProposedApi {
    private static final Logger LOG = Logger.getLogger(ProposedApi.class.getName());

    static final String PROPOSED = WebServer.API + "/proposed";
    /** {@code {"site", "tests": [keys]}}: those to build, out of sight. */
    static final String BUILD = WebServer.API + "/proposed/build";
    static final String STOP = WebServer.API + "/proposed/stop";
    /** {@code {"site"}}: the model chosen asked what the site is for. */
    static final String PURPOSE = WebServer.API + "/proposed/purpose";

    private ProposedApi() {}

    static void endpoints(WebServer server, JTests application) {
        server.get(PROPOSED, answer(ex -> ex.query("site", ""), application))
                .post(BUILD, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    List<String> keys = body.get("tests") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
                    application.buildProposed(site(body), keys);
                    return site(body);
                }, application))
                .post(STOP, answer(ex -> {
                    String site = site(ex.jsonObject());
                    application.proposedTests().stop(site);
                    return site;
                }, application))
                .post(PURPOSE, answer(ex -> {
                    String site = site(ex.jsonObject());
                    application.proposedTests().askPurpose(site);
                    return site;
                }, application));
    }

    private static String site(Map<String, Object> body) { return body.get("site") == null ? "" : String.valueOf(body.get("site")); }

    /** What a call does: the site whose proposals are answered after it. */
    @FunctionalInterface
    private interface ProposedCall {
        String call(Exchange ex) throws Exception;
    }

    private static WebServer.Endpoint answer(ProposedCall call, JTests application) {
        return ex -> {
            try {
                return proposed(application, application.workbench().sites().require(call.call(ex)), ex.language());
            } catch (JTestsException refused) {
                LOG.info(() -> ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " refused: " + refused.getMessage());
                Map<String, Object> out = Json.obj();
                out.put("error", refused.said().in(ex.language()));
                return Answer.json(409, out);
            }
        };
    }

    /**
     * A site's proposals: what the site is for (empty when it is not known), when its map was made and whether it is
     * whole, the suite the tests built are in (empty before the first), the building under way or the last, and each
     * test: its key, its kind, its name, what it does and checks, whether it leaves something on the site, the saved
     * test it became, why it could not be built.
     */
    static Map<String, Object> proposed(JTests application, Site site, Locale language) {
        ProposedTests.State state = application.proposedTests().state(site.id());
        Map<String, Object> out = Json.obj();
        out.put("site", site.id());
        out.put("purpose", state.purpose());
        out.put("analysedAt", state.analysedAt());
        out.put("complete", state.complete());
        out.put("suite", state.suite());
        Map<String, Object> building = Json.obj();
        building.put("running", state.building().running());
        building.put("title", state.building().title());
        building.put("done", state.building().done());
        building.put("of", state.building().of());
        building.put("waiting", state.building().waiting().isEmpty() ? null : state.building().waiting().in(language));
        building.put("note", state.building().note().in(language));
        out.put("building", building);
        out.put("tests", state.proposals().stream().map(one -> {
            Map<String, Object> test = Json.obj();
            test.put("key", one.key());
            test.put("kind", one.suggestion().kind().name().toLowerCase(Locale.ROOT));
            test.put("title", one.suggestion().title());
            // the number each run draws, as a person reads it
            test.put("does", one.key().replace(BrowserStep.RUN, "…"));
            test.put("writes", one.suggestion().writes());
            test.put("test", one.test());
            test.put("why", one.why().in(language));
            return test;
        }).toList());
        return out;
    }
}
