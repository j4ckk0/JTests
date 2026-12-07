package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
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

import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;

/**
 * The language models JTests can ask, made from the user's settings: the integrated one when this program carries it,
 * Ollama, a server, Claude. The last one made is kept while the settings stay the same — a Claude client holds its own
 * connections, which every step would otherwise open again; the integrated model is one for the program, its server
 * started once. Closed with the program.
 */
public final class ModelCatalogue implements LanguageModels, AutoCloseable {

    private final Optional<EmbeddedModel> embedded = EmbeddedModel.find();
    private ModelSettings lastSettings;
    private LanguageModel lastModel;

    @Override
    public synchronized LanguageModel of(ModelSettings settings) {
        if (!settings.equals(lastSettings)) {
            // the model it replaces lets go of its connections; the integrated one stays, the program's
            if (lastModel instanceof ClaudeModel replaced) replaced.close();
            lastModel = switch (settings.provider()) {
                case EMBEDDED -> embedded.orElseThrow(() -> new IllegalStateException("no integrated model in this program"));
                case OLLAMA -> new OpenAiCompatibleModel("Ollama", settings.url(), settings.model(), settings.apiKey(), true);
                case OPENAI_COMPATIBLE -> new OpenAiCompatibleModel("The server", settings.url(), settings.model(), settings.apiKey(), false);
                case CLAUDE -> new ClaudeModel(settings.model(), settings.apiKey());
                case NONE -> throw new IllegalArgumentException("no model chosen");
            };
            lastSettings = settings;
        }
        return lastModel;
    }

    @Override
    public List<String> available(ModelSettings settings) throws ModelException {
        return switch (settings.provider()) {
            case OLLAMA -> OpenAiCompatibleModel.models("Ollama", settings.url(), settings.apiKey(), true);
            case OPENAI_COMPATIBLE -> OpenAiCompatibleModel.models("The server", settings.url(), settings.apiKey(), false);
            case CLAUDE -> ClaudeModel.models(settings.apiKey());
            case NONE, EMBEDDED -> List.of();
        };
    }

    @Override
    public boolean offers(ModelSettings.Provider provider) {
        return provider != ModelSettings.Provider.EMBEDDED || embedded.isPresent();
    }

    /** The program's end: the Claude client's connections let go, the integrated model's server stopped. */
    @Override
    public synchronized void close() {
        if (lastModel instanceof ClaudeModel claude) claude.close();
        embedded.ifPresent(EmbeddedModel::close);
    }
}
