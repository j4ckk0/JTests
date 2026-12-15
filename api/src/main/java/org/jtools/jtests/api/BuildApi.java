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
import static org.jtools.jtests.api.ApiBodies.number;
import static org.jtools.jtests.api.ApiBodies.text;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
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
import org.jtools.jtests.core.build.BuildSession;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatCommand;
import org.jtools.jtests.core.build.LoginMissingException;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.prompt.PagePrompt;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * Build's endpoints: the test it works on — a saved one chosen, or a new one named —; the conversation, each
 * message a change of the steps or what the test should do, which JTests builds alone and says as it goes, every
 * change saved; the step buttons' changes, each the command itself ({@link ChatCommand}), never a sentence; Demo
 * playing the steps in a browser window, step by step or to the end; the page read or analysed. Each action answers
 * the whole Build state ({@link #state}); the page reads it again while JTests works. One refused for want of the
 * site's login says so beside its reason ({@link #chat}).
 */
final class BuildApi {

    private static final Logger LOG = Logger.getLogger(BuildApi.class.getName());

    static final String STATE = WebServer.API + "/chat";
    static final String CONNECT = WebServer.API + "/chat/connect";
    static final String CONFIRM_LOGIN = WebServer.API + "/chat/connect/confirm";
    static final String DISCONNECT = WebServer.API + "/chat/disconnect";
    static final String TEST = WebServer.API + "/chat/test";
    static final String SITE = WebServer.API + "/chat/site";
    static final String CREATE = WebServer.API + "/chat/create";
    static final String NAME = WebServer.API + "/chat/name";
    static final String SAY = WebServer.API + "/chat/say";
    static final String STEP_REMOVE = WebServer.API + "/chat/steps/remove";
    static final String STEP_MOVE = WebServer.API + "/chat/steps/move";
    static final String STEP_RENAME = WebServer.API + "/chat/steps/rename";
    static final String STEP_LOGIN_BY_HAND = WebServer.API + "/chat/steps/login-by-hand";
    /** "Let me show you", and "done": the user's actions in the window become steps. */
    static final String SHOW = WebServer.API + "/chat/show";
    static final String SHOW_DONE = WebServer.API + "/chat/show/done";
    static final String STOP = WebServer.API + "/chat/stop";
    static final String LAST_RUN = WebServer.API + "/chat/run";
    static final String DEMO = WebServer.API + "/chat/demo";
    static final String DEMO_NEXT = WebServer.API + "/chat/demo/next";
    static final String DEMO_PLAY = WebServer.API + "/chat/demo/play";
    static final String DEMO_PAUSE = WebServer.API + "/chat/demo/pause";
    static final String DEMO_STOP = WebServer.API + "/chat/demo/stop";
    static final String DOM = WebServer.API + "/chat/page/dom";
    static final String ANALYSE = WebServer.API + "/chat/page/analyse";

    private BuildApi() {}

    static void endpoints(WebServer server, JTests application) {
        server.get(STATE, chat(ex -> application.state()))
                .post(CONNECT, chat(ex -> application.connect(text(ex.jsonObject(), "site"))))
                .post(CONFIRM_LOGIN, chat(ex -> application.confirmLoggedIn()))
                .post(DISCONNECT, chat(ex -> application.disconnect()))
                .post(TEST, chat(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return application.chooseTest(text(body, "site"), text(body, "name"));
                }))
                .post(SITE, chat(ex -> application.switchSite(text(ex.jsonObject(), "site"))))
                .post(CREATE, chat(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return application.createTest(text(body, "site"), text(body, "name"));
                }))
                .get(NAME, ex -> {
                    Map<String, Object> out = Json.obj();
                    out.put("refusal", application.nameRefusal(ex.query("site", ""), ex.query("name", "")));
                    return out;
                })
                .post(SAY, chat(ex -> application.chat(text(ex.jsonObject(), "message"))))
                // the step buttons: the command itself, which the chat shows as the words it stands for
                .post(STEP_REMOVE, chat(ex -> application.chat(new ChatCommand.Remove(number(ex.jsonObject(), "number")))))
                .post(STEP_MOVE, chat(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return application.chat(new ChatCommand.Move(number(body, "number"), number(body, "target"), flag(body, "before")));
                }))
                .post(STEP_RENAME, chat(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return application.chat(new ChatCommand.Rename(number(body, "number"), text(body, "caption")));
                }))
                .post(STEP_LOGIN_BY_HAND, chat(ex -> application.chat(new ChatCommand.LoginByHand())))
                .post(SHOW, chat(ex -> application.chat(new ChatCommand.ShowYou())))
                .post(SHOW_DONE, chat(ex -> application.chat(new ChatCommand.DoneShowing())))
                .post(STOP, chat(ex -> application.stopWork()))
                .get(LAST_RUN, ex -> {
                    Map<String, Object> out = Json.obj();
                    out.put("run", application.lastRun().map(run -> WorkbenchApi.run(run, true)).orElse(null));
                    return out;
                })
                .post(DEMO, chat(ex -> application.startDemo(playPause(ex))))
                .post(DEMO_NEXT, chat(ex -> application.demoNext()))
                .post(DEMO_PLAY, chat(ex -> application.playDemo(playPause(ex))))
                .post(DEMO_PAUSE, chat(ex -> application.pauseDemo()))
                .post(DEMO_STOP, chat(ex -> application.stopDemo()))
                .get(DOM, ex -> dom(application.readDom()))
                .post(ANALYSE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    String question = text(body, "question");
                    return Map.of("question", PagePrompt.asked(question),
                            "answer", application.analysePage(question, PagePrompt.View.fromJsonName(text(body, "view"))));
                });
    }

    /** A call of Build: the state it leaves. */
    @FunctionalInterface
    private interface ChatCall {
        BuildState answer(Exchange ex) throws Exception;
    }

    /**
     * The endpoint of a call of Build: the whole Build state it leaves, its sentences in the page's language. Refused
     * for want of the site's login ({@link LoginMissingException}), it is a 409 that says so beside its reason —
     * {@code {"error", "needsLogin": true}} —, for the page to offer to give the login there; any other refusal of
     * JTests' is a 409 {@code {"error"}}, said in the page's language too.
     */
    private static WebServer.Endpoint chat(ChatCall call) {
        return ex -> {
            try {
                return state(call.answer(ex), ex.language());
            } catch (JTestsException refused) {
                LOG.info(() -> ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " refused: " + refused.getMessage());
                Map<String, Object> out = Json.obj();
                out.put("error", refused.said().in(ex.language()));
                if (refused instanceof LoginMissingException) out.put("needsLogin", true);
                return Answer.json(409, out);
            }
        };
    }

    /** The Build state, its chat's lines written in that language. */
    static Map<String, Object> state(BuildState state, Locale language) {
        Map<String, Object> out = Json.obj();
        out.put("site", state.siteId());
        out.put("connection", state.connection().jsonName());
        out.put("url", state.url());
        out.put("message", state.said().in(language));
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
        out.put("checks", state.checks());
        out.put("testSource", state.testSource());
        out.put("ready", state.ready());
        out.put("demo", demo(state.demo(), language));
        out.put("windowShown", state.windowShown());
        out.put("chat", state.chat().stream().map(entry -> Map.of("kind", entry.kind().jsonName(), "text", entry.said().in(language))).toList());
        out.put("working", state.working());
        out.put("showing", state.showing());
        return out;
    }

    /** The demo under way: the step Next does — 0 once over —; null when there is none. */
    static Map<String, Object> demo(BuildState.DemoState demo, Locale language) {
        if (demo == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("current", demo.currentNumber());
        out.put("over", demo.over());
        out.put("failure", demo.failure() == null ? null : demo.failure().in(language));
        out.put("playing", demo.playing());
        return out;
    }

    /** The test's login, step 2, its form's steps all numbered 2; null when the test has none. */
    static Map<String, Object> login(BuildState.TestLogin login) {
        if (login == null) return null;
        Map<String, Object> out = Json.obj();
        out.put("number", TestPlan.LOGIN_STEP);
        out.put("steps", login.steps().stream().map(step -> ApiSteps.step(step, TestPlan.LOGIN_STEP)).toList());
        out.put("byHand", login.byHand());
        out.put("added", login.addedForThisTest());
        return out;
    }

    static Map<String, Object> dom(Browser.PageDom dom) {
        Map<String, Object> out = Json.obj();
        out.put("url", dom.url());
        out.put("frames", dom.frames().stream().map(frame -> Map.of("url", frame.url(), "html", frame.html())).toList());
        out.put("text", dom.asText());
        return out;
    }

    private static Duration playPause(Exchange ex) throws IOException {
        Object pause = ex.jsonObject().get("pauseMs");
        if (pause == null) return BuildSession.DEFAULT_PLAY_PAUSE;
        if (pause instanceof Number ms) return Duration.ofMillis(ms.longValue());
        throw new IllegalArgumentException("pauseMs: a number of milliseconds");
    }
}
