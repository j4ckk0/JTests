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

import static org.jtools.jtests.api.ApiBodies.text;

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
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.variant.Variant;
import org.jtools.jtests.core.variant.VariantPlayer.Outcome;
import org.jtools.jtests.core.variant.Variants;
import org.jtools.jtests.core.workbench.Site;

/**
 * The monkey test's routes: whether a site lets its variants send its forms, a test's variants played out of sight,
 * followed and stopped, and a variant kept as a test. Each answers the site's play, its sentences in the page's
 * language.
 */
final class VariantsApi {
    private static final Logger LOG = Logger.getLogger(VariantsApi.class.getName());

    static final String VARIANTS = WebServer.API + "/variants";
    /** {@code {"site", "allowed"}}: the site's variants may send its forms, or no longer. */
    static final String ALLOW = WebServer.API + "/variants/allow";
    static final String PLAY = WebServer.API + "/variants/play";
    static final String STOP = WebServer.API + "/variants/stop";
    /** {@code {"site", "variant", "check"}}: that variant kept as a test, verifying that check of its outcome. */
    static final String KEEP = WebServer.API + "/variants/keep";

    private VariantsApi() {}

    static void endpoints(WebServer server, JTests application) {
        Variants variants = application.variants();
        server.get(VARIANTS, play(ex -> ex.query("site", ""), application))
                .post(ALLOW, play(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.workbench().sites().letVariantsSend(text(body, "site"), Boolean.TRUE.equals(body.get("allowed")));
                    return text(body, "site");
                }, application))
                .post(PLAY, play(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.playVariants(text(body, "site"), text(body, "test"));
                    return text(body, "site");
                }, application))
                .post(STOP, play(ex -> {
                    String site = text(ex.jsonObject(), "site");
                    variants.stop(site);
                    return site;
                }, application))
                .post(KEEP, play(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    int check = body.get("check") instanceof Number number ? number.intValue() : -1;
                    variants.keep(text(body, "site"), text(body, "variant"), check);
                    return text(body, "site");
                }, application));
    }

    /** What a call on a site's variants does: the site whose play is answered after it. */
    @FunctionalInterface
    private interface VariantsCall {
        String call(Exchange ex) throws Exception;
    }

    /** The endpoint of a call: the site's play after it; a refusal of JTests' a 409 {@code {"error"}}, in the page's language. */
    private static WebServer.Endpoint play(VariantsCall call, JTests application) {
        return ex -> {
            try {
                return play(application, application.workbench().sites().require(call.call(ex)), ex.language());
            } catch (JTestsException refused) {
                LOG.info(() -> ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " refused: " + refused.getMessage());
                Map<String, Object> out = Json.obj();
                out.put("error", refused.said().in(ex.language()));
                return Answer.json(409, out);
            }
        };
    }

    /**
     * A site's play: whether its variants may send its forms, the test played, under way or not, how many of how many,
     * why it stopped short, and each variant played — its name, the step it changes and how (a walk's clicks), how the
     * site took it and at which step, whether it is a finding and how it may be kept, the base's page there and its
     * own, why a step failed, the checks that held there, and the errors its pages had that the base's had not.
     */
    static Map<String, Object> play(JTests application, Site site, Locale language) {
        Variants.Play play = application.variants().play(site.id());
        Map<String, Object> out = Json.obj();
        out.put("site", site.id());
        out.put("mayPlay", site.variantsMaySend());
        out.put("test", play.testName());
        out.put("running", play.running());
        out.put("played", play.played());
        out.put("of", play.of());
        out.put("note", play.note().in(language));
        out.put("outcomes", play.outcomes().stream().map(outcome -> outcome(outcome, language)).toList());
        return out;
    }

    private static Map<String, Object> outcome(Outcome outcome, Locale language) {
        Map<String, Object> out = Json.obj();
        out.put("name", outcome.variant().className());
        int changed = outcome.variant().stepNumber();
        out.put("step", changed);
        out.put("family", outcome.variant().family().name().toLowerCase(Locale.ROOT));
        out.put("kind", outcome.variant().kind());
        TestPlan plan = outcome.variant().plan();
        int index = changed - plan.firstStepNumber();
        // a random walk's steps are those it took, from its first: none when it could not reach the page it starts from
        out.put("caption", index < plan.steps().size() ? plan.steps().get(index).action().caption() : "");
        out.put("walk", outcome.variant().family() == Variant.Family.RANDOM
                ? plan.steps().subList(Math.min(index, plan.steps().size()), plan.steps().size()).stream().map(step -> step.action().caption()).toList()
                : List.of());
        out.put("verdict", outcome.verdict().name().toLowerCase(Locale.ROOT));
        out.put("found", outcome.found());
        out.put("keep", switch (outcome.keeping()) {
            case WHOLE -> "whole";
            case WITH_A_CHECK -> "check";
            case NO -> "none";
        });
        out.put("at", outcome.stepNumber());
        out.put("why", outcome.why().in(language));
        out.put("base", reaction(outcome.base()));
        out.put("seen", reaction(outcome.seen()));
        List<Map<String, Object>> checks = outcome.checks().stream().map(check -> ApiSteps.step(check, outcome.stepNumber())).toList();
        out.put("checks", checks);
        out.put("errors", outcome.errors());
        return out;
    }

    private static Map<String, Object> reaction(PageReaction reaction) {
        if (reaction == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("url", reaction.url());
        out.put("status", reaction.status());
        out.put("title", reaction.title());
        out.put("headings", reaction.headings());
        out.put("messages", reaction.messages());
        out.put("invalidFields", reaction.invalidFields());
        out.put("dialogs", reaction.dialogs());
        out.put("scriptErrors", reaction.scriptErrors());
        out.put("failedRequests", reaction.failedRequests());
        return out;
    }
}
