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
import org.jtools.jtests.core.step.GuideStep;

/**
 * The chat's endpoints: a site opened in the guided browser with its login, the guide step by step, the page read
 * or analysed, the guide saved as a test. Each guide action answers the whole chat state ({@link #state}).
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
    static final String SAVE = WebServer.API + "/chat/save";
    static final String DOM = WebServer.API + "/chat/page/dom";
    static final String ANALYSE = WebServer.API + "/chat/page/analyse";
    /** The pause before each step of a replay when the page names none, and the longest it may name. */
    static final long REPLAY_PAUSE_MS = 1500, MAX_REPLAY_PAUSE_MS = 10_000;

    private GuideApi() {}

    static void endpoints(WebServer server, JTests application) {
        GuideSession guide = application.guide();
        server.get(STATE, ex -> state(guide.state()))
                .post(CONNECT, ex -> state(application.connect(text(ex.jsonObject(), "site"))))
                .post(CONFIRM_LOGIN, ex -> state(guide.confirmLoggedIn()))
                .post(DISCONNECT, ex -> state(guide.disconnect()))
                .post(GUIDE, ex -> state(guide.startGuide(text(ex.jsonObject(), "request"))))
                .post(NEXT, ex -> state(guide.proposeNext()))
                .post(PERFORM, ex -> state(guide.performProposal()))
                .post(REJECT, ex -> state(guide.rejectProposal(text(ex.jsonObject(), "reason"))))
                .post(REPLAY, ex -> state(guide.replay(replayPause(ex))))
                .post(SAVE, ex -> WorkbenchApi.test(application.saveGuide(text(ex.jsonObject(), "name"))))
                .get(DOM, ex -> dom(guide.readDom()))
                .post(ANALYSE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    return Map.of("answer", guide.analysePage(text(body, "question"), view(text(body, "view"))));
                });
    }

    static Map<String, Object> state(GuideSession.State state) {
        Map<String, Object> out = Json.obj();
        out.put("site", state.siteId());
        out.put("connection", state.connection().jsonName());
        out.put("url", state.url());
        out.put("message", state.message());
        out.put("request", state.request());
        List<Map<String, Object>> steps = new ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) steps.add(step(state.steps().get(i), i + 1));
        out.put("steps", steps);
        out.put("proposal", state.proposal() == null ? null : step(state.proposal(), state.steps().size() + 1));
        out.put("finished", state.finished());
        out.put("testName", state.testName());
        out.put("checks", state.checks());
        out.put("testSource", state.testSource());
        return out;
    }

    static Map<String, Object> step(GuideStep step, int number) {
        Map<String, Object> out = Json.obj();
        out.put("number", number);
        out.put("action", step.action().jsonName());
        out.put("target", step.target() == null ? null : step.target().describe());
        out.put("value", step.value());
        out.put("caption", step.caption());
        out.put("check", step.action().isCheck());
        return out;
    }

    static Map<String, Object> dom(GuidedBrowser.PageDom dom) {
        Map<String, Object> out = Json.obj();
        out.put("url", dom.url());
        out.put("frames", dom.frames().stream().map(frame -> Map.of("url", frame.url(), "html", frame.html())).toList());
        return out;
    }

    static PagePrompt.View view(String name) {
        return switch (name) {
            case "", "screenshot" -> PagePrompt.View.SCREENSHOT;
            case "dom" -> PagePrompt.View.DOM;
            default -> throw new IllegalArgumentException("view: screenshot or dom");
        };
    }

    private static Duration replayPause(Exchange ex) throws IOException {
        Object pause = ex.jsonObject().get("pauseMs");
        long ms = pause instanceof Number number ? number.longValue() : REPLAY_PAUSE_MS;
        if (ms < 0 || ms > MAX_REPLAY_PAUSE_MS) throw new IllegalArgumentException("pauseMs: from 0 to " + MAX_REPLAY_PAUSE_MS);
        return Duration.ofMillis(ms);
    }
}
