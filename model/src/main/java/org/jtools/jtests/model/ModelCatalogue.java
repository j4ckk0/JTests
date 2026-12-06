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

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;

/**
 * The language models JTests can ask, made from the user's settings. The last one made is kept while the settings
 * stay the same: a Claude client holds its own connections, which every step would otherwise open again.
 */
public final class ModelCatalogue implements LanguageModels {

    private ModelSettings lastSettings;
    private LanguageModel lastModel;

    @Override
    public synchronized LanguageModel of(ModelSettings settings) {
        if (!settings.equals(lastSettings)) {
            lastModel = switch (settings.provider()) {
                case OLLAMA -> new OpenAiCompatibleModel("Ollama", settings.url(), settings.model(), settings.apiKey());
                case OPENAI_COMPATIBLE -> new OpenAiCompatibleModel("The server", settings.url(), settings.model(), settings.apiKey());
                case CLAUDE -> new ClaudeModel(settings.model(), settings.apiKey());
                case NONE -> throw new IllegalArgumentException("no model chosen");
            };
            lastSettings = settings;
        }
        return lastModel;
    }
}
