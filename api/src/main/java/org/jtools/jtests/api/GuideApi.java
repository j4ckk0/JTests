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
import org.jtools.jtests.core.guide.GuideState;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * The chat's endpoints: the test the chat works on — a saved one chosen, or a new one named —; the conversation, each
 * message a change of the steps or what the test should do, which JTests builds alone and says as it goes, every
 * change saved; the steps edited; Demo playing them in a browser window, step by step or to the end; the page read or
 * analysed. Each action answers the whole chat state ({@link #state}); the page reads it again while JTests works.
 */
final class GuideApi {

    static final String STATE = WebServer.API + "/chat";
    static final String CONNECT = WebServer.API + "/chat/connect";
    static final String CONFIRM_LOGIN = WebServer.API + "/chat/connect/confirm";
    static final String DISCONNECT = WebServer.API + "/chat/disconnect";
    static final String TEST = WebServer.API + "/chat/test";
    static final String SITE = WebServer.API + "/chat/site";
    static final String CREATE = WebServer.API + "/chat/create";
    static final String NAME = WebServer.API + "/chat/name";
    static final String SAY = WebServer.API + "/chat/say";
    static final String STOP = WebServer.API + "/chat/stop";
    static final String STEPS = WebServer.API + "/chat/steps";
    static final String LAST_RUN = WebServer.API + "/chat/run";
    static final String DEMO = WebServer.API + "/chat/demo";
    static final String DEMO_NEXT = WebServer.API + "/chat/demo/next";
    static final String DEMO_PLAY = WebServer.API + "/chat/demo/play";
    static final String DEMO_PAUSE = WebServer.API + "/chat/demo/pause";
    static final String DEMO_STOP = WebServer.API + "/chat/demo/stop";
    static final String DOM = WebServer.API + "/chat/page/dom";
    static final String ANALYSE = WebServer.API + "/chat/page/analyse";

    private GuideApi() {}

    static void endpoints(WebServer server, JTests application) {
        GuideSession guide = application.guide();
        server.get(STATE, ex -> {
                    // the port the page is served on: what tells JTests itself from a site under test
                    application.servedOn(ex.getLocalAddress().getPort());
                    return state(guide.state());
                })
                .post(CONNECT, ex -> state(application.connect(text(ex.jsonObject(), "site"))))
                .post(CONFIRM_LOGIN, ex -> state(guide.confirmLoggedIn()))
                .post(DISCONNECT, ex -> state(guide.disconnect()))
                .post(TEST, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return state(application.chooseTest(text(body, "site"), text(body, "name")));
                })
                .post(SITE, ex -> state(application.switchSite(text(ex.jsonObject(), "site"))))
                .post(CREATE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return state(application.createTest(text(body, "site"), text(body, "name")));
                })
                .get(NAME, ex -> {
                    Map<String, Object> out = Json.obj();
                    out.put("refusal", application.nameRefusal(ex.query("site", ""), ex.query("name", "")));
                    return out;
                })
                .post(SAY, ex -> state(application.chat(text(ex.jsonObject(), "message"))))
                .post(STOP, ex -> state(application.stopWork()))
                .post(STEPS, ex -> state(application.editSteps(WorkbenchApi.planEdits(ex.jsonObject()))))
                .get(LAST_RUN, ex -> {
                    Map<String, Object> out = Json.obj();
                    out.put("run", application.lastRun().map(run -> WorkbenchApi.run(run, true)).orElse(null));
                    return out;
                })
                .post(DEMO, ex -> state(application.playDemo(playPause(ex))))
                .post(DEMO_NEXT, ex -> state(guide.demoNext()))
                .post(DEMO_PLAY, ex -> state(guide.playDemo(playPause(ex))))
                .post(DEMO_PAUSE, ex -> state(guide.pauseDemo()))
                .post(DEMO_STOP, ex -> state(guide.stopDemo()))
                .get(DOM, ex -> dom(guide.readDom()))
                .post(ANALYSE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    String question = text(body, "question");
                    return Map.of("question", PagePrompt.asked(question),
                            "answer", guide.analysePage(question, PagePrompt.View.fromJsonName(text(body, "view"))));
                });
    }

    static Map<String, Object> state(GuideState state) {
        Map<String, Object> out = Json.obj();
        out.put("site", state.siteId());
        out.put("connection", state.connection().jsonName());
        out.put("url", state.url());
        out.put("message", state.message());
        out.put("testName", state.testName());
        out.put("request", state.request());
        Map<String, Object> open = Json.obj();
        open.put("number", TestPlan.OPEN_STEP);
        open.put("url", state.url());
        out.put("open", open);
        out.put("login", login(state.login()));
        List<Map<String, Object>> steps = new ArrayList<>();
        int first = state.firstStepNumber();
        out.put("firstStepNumber", first);
        for (int i = 0; i < state.steps().size(); i++) steps.add(ApiSteps.planStep(state.steps().get(i), first + i));
        out.put("steps", steps);
        out.put("proposal", state.proposal() == null ? null : ApiSteps.step(state.proposal(), state.proposalNumber()));
        out.put("expecting", state.expecting());
        out.put("finished", state.finished());
        out.put("checks", state.checks());
        out.put("testSource", state.testSource());
        out.put("ready", state.ready());
        out.put("demo", demo(state.demo()));
        out.put("windowShown", state.windowShown());
        out.put("chat", state.chat().stream().map(entry -> Map.of("kind", entry.kind().jsonName(), "text", entry.text())).toList());
        out.put("working", state.working());
        return out;
    }

    /** The demo under way: the step Next does — 0 once over —; null when there is none. */
    static Map<String, Object> demo(GuideState.DemoState demo) {
        if (demo == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("current", demo.currentNumber());
        out.put("over", demo.over());
        out.put("failure", demo.failure());
        out.put("playing", demo.playing());
        return out;
    }

    /** The test's login, step 1, its form's steps all numbered 1; null when the test has none. */
    static Map<String, Object> login(GuideState.TestLogin login) {
        if (login == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("number", TestPlan.LOGIN_STEP);
        out.put("steps", login.steps().stream().map(step -> ApiSteps.step(step, TestPlan.LOGIN_STEP)).toList());
        out.put("byHand", login.byHand());
        out.put("added", login.addedForThisTest());
        return out;
    }

    static Map<String, Object> dom(GuidedBrowser.PageDom dom) {
        Map<String, Object> out = Json.obj();
        out.put("url", dom.url());
        out.put("frames", dom.frames().stream().map(frame -> Map.of("url", frame.url(), "html", frame.html())).toList());
        out.put("text", dom.asText());
        return out;
    }

    private static Duration playPause(Exchange ex) throws IOException {
        Object pause = ex.jsonObject().get("pauseMs");
        if (pause == null) return GuideSession.DEFAULT_PLAY_PAUSE;
        if (pause instanceof Number ms) return Duration.ofMillis(ms.longValue());
        throw new IllegalArgumentException("pauseMs: a number of milliseconds");
    }
}
