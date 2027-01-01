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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.StepJson;
import org.jtools.jtests.core.step.StepParser;

/**
 * A plan as the workspace keeps it, beside its test: {@code {"url", "origin", "login": [step…], "loginByHand",
 * "start": step, "steps": [{"step", "expected"}…]}}, each step in the shape a model answers. Read back, every step goes
 * through {@link StepParser} again, its navigation held to the site's origin: a file is not trusted more than a model.
 */
final class PlanJson {

    private PlanJson() {}

    static Map<String, Object> of(TestPlan plan) {
        Map<String, Object> json = Json.obj();
        json.put("url", plan.url().toString());
        json.put("origin", plan.origin().toString());
        json.put("login", plan.loginSteps().stream().map(StepJson::of).toList());
        json.put("loginByHand", plan.loginByHand());
        json.put("start", plan.start() == null ? null : StepJson.of(plan.start()));
        json.put("steps", plan.steps().stream().map(step -> {
            Map<String, Object> one = Json.obj();
            one.put("step", StepJson.of(step.action()));
            one.put("expected", step.expected() == null ? null : StepJson.of(step.expected()));
            return one;
        }).toList());
        return json;
    }

    /** The plan of a test: refused, with why, when a step is not one a guide could have made. */
    static TestPlan read(String className, String request, Map<?, ?> json) throws InvalidStepException {
        URI url = address(json.get("url"));
        if (url == null) throw new InvalidStepException("The plan has no address.");
        URI stored = address(json.get("origin"));
        // the origin the site answered on is kept only if it is the same site: www. or not, never another
        URI origin = stored != null && WebAddress.sameSite(stored, url) ? stored : WebAddress.originOf(url);
        List<BrowserStep> login = new ArrayList<>();
        if (json.get("login") instanceof List<?> steps) for (Object step : steps) login.add(step(step, origin));
        BrowserStep start = json.get("start") == null ? null : step(json.get("start"), origin);
        List<PlanStep> steps = new ArrayList<>();
        if (json.get("steps") instanceof List<?> all) {
            for (Object one : all) {
                if (!(one instanceof Map<?, ?> planStep)) throw new InvalidStepException("A plan's step is an object.");
                BrowserStep action = step(planStep.get("step"), origin);
                BrowserStep expected = planStep.get("expected") == null ? null : step(planStep.get("expected"), origin);
                if (expected != null && !expected.action().isCheck()) throw new InvalidStepException("An expected result is a check.");
                steps.add(new PlanStep(action, expected));
            }
        }
        return new TestPlan(className, request, url, origin, login, Boolean.TRUE.equals(json.get("loginByHand")), start, steps);
    }

    private static BrowserStep step(Object json, URI origin) throws InvalidStepException {
        if (!(json instanceof Map<?, ?> step)) throw new InvalidStepException("A plan's step is an object.");
        return StepParser.stored(step, origin);
    }

    private static URI address(Object value) {
        if (!(value instanceof String text)) return null;
        try {
            return WebAddress.parse(text);
        } catch (RuntimeException notAnAddress) {
            return null;
        }
    }
}
