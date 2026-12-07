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

import java.util.Map;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.port.ModelSettings;

/**
 * JTests's HTTP API: each endpoint reads the request, asks {@link JTests}, and turns its answer into JSON. A
 * translation and nothing more: a rule found here belongs in core. The chat's endpoints are {@link GuideApi}'s, the
 * sites', tests', suites' and runs' {@link WorkbenchApi}'s, the language model's here; the page's TypeScript mirror
 * of them all is frontend/src/app/api.service.ts. A refusal is {"error"} with 409 (not now) or 400 (malformed). The
 * credentials come in, and never go out; nor does the API key.
 */
public final class JTestsApi {

    public static final String MODEL = WebServer.API + "/model";
    public static final String MODELS_AVAILABLE = WebServer.API + "/model/available";

    private JTestsApi() {}

    /** Registers the endpoints on the server, answered by the application. */
    public static WebServer endpoints(WebServer server, JTests application) {
        GuideApi.endpoints(server, application);
        WorkbenchApi.endpoints(server, application.workbench());
        return server
                .get(MODEL, ex -> model(application))
                .post(MODEL, ex -> {
                    application.useModel(modelSettings(ex.jsonObject()));
                    return model(application);
                })
                .post(MODELS_AVAILABLE, ex -> Map.of("models", application.availableModels(modelSettings(ex.jsonObject()))))
                .refuse(JTestsException.class, 409);
    }

    static Map<String, Object> model(JTests application) {
        ModelSettings model = application.modelSettings();
        Map<String, Object> out = Json.obj();
        out.put("provider", model.provider().jsonName());
        out.put("url", model.url());
        out.put("model", model.model());
        out.put("remote", model.provider().isRemote());
        out.put("apiKeySet", application.apiKeySet());
        out.put("ready", model.isComplete());
        out.put("embedded", application.offers(ModelSettings.Provider.EMBEDDED));
        // what the page offers when the user picks a provider
        out.put("ollamaUrl", ModelSettings.OLLAMA_URL);
        out.put("claudeModel", ModelSettings.CLAUDE_MODEL);
        return out;
    }

    static ModelSettings modelSettings(Map<String, Object> body) {
        ModelSettings.Provider provider = ModelSettings.Provider.fromJsonName(text(body, "provider"))
                .orElseThrow(() -> new IllegalArgumentException("provider: none, embedded, ollama, openai-compatible or claude"));
        return new ModelSettings(provider, text(body, "url"), text(body, "model"), text(body, "apiKey"));
    }
}
