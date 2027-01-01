package org.jtools.jtests.core.step;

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

import java.util.Map;

import org.jtools.framework.support.Json;

/**
 * A step as JSON, in the very shape a model answers it — {@code {"action", "target": {"by", "role", "name"}, "value",
 * "caption"}} — so that a step stored in a plan is read back by {@link StepParser}, with the same checks.
 */
public final class StepJson {

    private StepJson() {}

    public static Map<String, Object> of(BrowserStep step) {
        Map<String, Object> json = Json.obj();
        json.put("action", step.action().jsonName());
        if (step.target() != null) {
            Map<String, Object> target = Json.obj();
            target.put("by", step.target().kind().jsonName());
            if (step.target().role() != null) target.put("role", step.target().role());
            target.put("name", step.target().text());
            json.put("target", target);
        }
        if (step.value() != null) json.put("value", step.value());
        json.put("caption", step.caption());
        return json;
    }
}
