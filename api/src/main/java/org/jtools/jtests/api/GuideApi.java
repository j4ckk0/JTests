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

import static org.jtools.jtests.api.ApiBodies.text;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.framework.server.Exchange;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.guide.GuideSession;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.script.GuidedTest;
import org.jtools.jtests.core.step.GuideStep;
import org.jtools.jtests.core.step.PlanStep;

/**
 * The chat's endpoints: a site opened in the guided browser with its login, the guide step by step with each step's
 * expected result, a new chat, a saved test's demo, the page read or analysed, the guide saved as a test. Each guide
 * action answers the whole chat state ({@link #state}).
 */
final class GuideApi {

    static final String STATE = WebServer.API + "/chat";
    static final String CONNECT = WebServer.API + "/chat/connect";
    static final String CONFIRM_LOGIN = WebServer.API + "/chat/connect/confirm";
    static final String DISCONNECT = WebServer.API + "/chat/disconnect";
    static final String GUIDE = WebServer.API + "/chat/guide";
    static final String NEXT = WebServer.API + "/chat/next";
    static final String PERFORM = WebServer.API + "/chat/perform";
    static final String REJECT = WebServer.API + "/chat/reject";
    static final String REPLAY = WebServer.API + "/chat/replay";
    static final String RESET = WebServer.API + "/chat/reset";
    static final String SKIP_EXPECTED = WebServer.API + "/chat/expected/skip";
    static final String DEMO = WebServer.API + "/chat/demo";
    static final String DEMO_NEXT = WebServer.API + "/chat/demo/next";
    static final String DEMO_STOP = WebServer.API + "/chat/demo/stop";
    static final String SAVE = WebServer.API + "/chat/save";
    static final String DOM = WebServer.API + "/chat/page/dom";
    static final String ANALYSE = WebServer.API + "/chat/page/analyse";

    private GuideApi() {}

    static void endpoints(WebServer server, JTests application) {
        GuideSession guide = application.guide();
        server.get(STATE, ex -> state(guide.state()))
                .post(CONNECT, ex -> state(application.connect(text(ex.jsonObject(), "site"))))
                .post(CONFIRM_LOGIN, ex -> state(guide.confirmLoggedIn()))
                .post(DISCONNECT, ex -> state(guide.disconnect()))
                .post(GUIDE, ex -> state(application.startGuide(text(ex.jsonObject(), "request"))))
                .post(NEXT, ex -> state(guide.proposeNext()))
                .post(PERFORM, ex -> state(guide.performProposal()))
                .post(REJECT, ex -> state(guide.rejectProposal(text(ex.jsonObject(), "reason"))))
                .post(REPLAY, ex -> state(guide.replay(replayPause(ex))))
                .post(RESET, ex -> state(guide.resetGuide()))
                .post(SKIP_EXPECTED, ex -> state(guide.skipExpected()))
                .post(DEMO, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return state(application.startDemo(text(body, "site"), text(body, "test")));
                })
                .post(DEMO_NEXT, ex -> state(guide.demoNext()))
                .post(DEMO_STOP, ex -> state(guide.stopDemo()))
                .post(SAVE, ex -> WorkbenchApi.test(application.saveGuide(text(ex.jsonObject(), "name"))))
                .get(DOM, ex -> dom(guide.readDom()))
                .post(ANALYSE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    String question = text(body, "question");
                    return Map.of("question", PagePrompt.asked(question),
                            "answer", guide.analysePage(question, PagePrompt.View.fromJsonName(text(body, "view"))));
                });
    }

    static Map<String, Object> state(GuideSession.State state) {
        Map<String, Object> out = Json.obj();
        out.put("site", state.siteId());
        out.put("connection", state.connection().jsonName());
        out.put("url", state.url());
        out.put("message", state.message());
        out.put("request", state.request());
        out.put("login", login(state.login()));
        List<Map<String, Object>> steps = new ArrayList<>();
        int first = state.firstStepNumber();
        out.put("firstStepNumber", first);
        for (int i = 0; i < state.steps().size(); i++) steps.add(planStep(state.steps().get(i), first + i));
        out.put("steps", steps);
        out.put("proposal", state.proposal() == null ? null : step(state.proposal(), state.proposalNumber()));
        out.put("expecting", state.expecting());
        out.put("finished", state.finished());
        out.put("testName", state.testName());
        out.put("checks", state.checks());
        out.put("testSource", state.testSource());
        out.put("demo", demo(state.demo()));
        return out;
    }

    /** The demo under way: its steps numbered, the one Next does; null when there is none. */
    static Map<String, Object> demo(GuideSession.DemoState demo) {
        if (demo == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("test", demo.testName());
        out.put("request", demo.request());
        out.put("hasLogin", demo.hasLogin());
        out.put("loginStep", GuidedTest.LOGIN_STEP);
        List<Map<String, Object>> steps = new ArrayList<>();
        for (int i = 0; i < demo.steps().size(); i++) steps.add(planStep(demo.steps().get(i), demo.firstStepNumber() + i));
        out.put("steps", steps);
        out.put("current", demo.currentNumber());
        out.put("over", demo.over());
        out.put("failure", demo.failure());
        return out;
    }

    /** The test's login, step 1, its form's steps all numbered 1; null when the test has none. */
    static Map<String, Object> login(GuideSession.TestLogin login) {
        if (login == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("number", GuidedTest.LOGIN_STEP);
        out.put("steps", login.steps().stream().map(step -> step(step, GuidedTest.LOGIN_STEP)).toList());
        out.put("byHand", login.byHand());
        out.put("added", login.addedForThisGuide());
        return out;
    }

    /** A step of the plan: its action, as {@link #step}, and its expected result, or null. */
    static Map<String, Object> planStep(PlanStep step, int number) {
        Map<String, Object> out = step(step.action(), number);
        out.put("expected", step.expected() == null ? null : step(step.expected(), number));
        return out;
    }

    static Map<String, Object> step(GuideStep step, int number) {
        Map<String, Object> out = Json.obj();
        out.put("number", number);
        out.put("action", step.action().jsonName());
        out.put("target", step.target() == null ? null : step.target().describe());
        out.put("value", step.value());
        out.put("caption", step.caption());
        out.put("shown", step.describe());
        out.put("check", step.action().isCheck());
        return out;
    }

    static Map<String, Object> dom(GuidedBrowser.PageDom dom) {
        Map<String, Object> out = Json.obj();
        out.put("url", dom.url());
        out.put("frames", dom.frames().stream().map(frame -> Map.of("url", frame.url(), "html", frame.html())).toList());
        out.put("text", dom.asText());
        return out;
    }

    private static Duration replayPause(Exchange ex) throws IOException {
        Object pause = ex.jsonObject().get("pauseMs");
        if (pause == null) return GuideSession.DEFAULT_REPLAY_PAUSE;
        if (pause instanceof Number ms) return Duration.ofMillis(ms.longValue());
        throw new IllegalArgumentException("pauseMs: a number of milliseconds");
    }
}
