package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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

import java.util.Map;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.step.BrowserStep;

/** A step as the API answers it, for Build's state and for a test's plan alike: numbered, and as a person reads it. */
final class ApiSteps {

    private ApiSteps() {}

    /** A step of the plan: its action, as {@link #step}, and its expected result, or null. */
    static Map<String, Object> planStep(PlanStep step, int number) {
        Map<String, Object> out = step(step.action(), number);
        out.put("expected", step.expected() == null ? null : step(step.expected(), number));
        return out;
    }

    static Map<String, Object> step(BrowserStep step, int number) {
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
}
