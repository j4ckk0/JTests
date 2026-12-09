package org.jtools.jtests.core;

/*-
 * #%L
 * JTests core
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
import java.util.function.Predicate;

import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;

/**
 * The language model the user chose, for Build and the sites' maps to ask. Its settings are kept in the store, its
 * API key in memory only — the one typed, else the one set before for the same provider at the same address, never
 * sent to another. A site's login is refused as a model or a key: a browser's password manager fills it into the
 * model's form, and the model would receive it.
 */
public final class ModelChoice {

    private final LanguageModels models;
    private final ModelSettingsStore store;
    /** Whether a text is a site's login given this session: one that must never reach a model. */
    private final Predicate<String> isSiteLogin;
    private volatile ModelSettings settings;

    ModelChoice(LanguageModels models, ModelSettingsStore store, Predicate<String> isSiteLogin) {
        this.models = models;
        this.store = store;
        this.isSiteLogin = isSiteLogin;
        ModelSettings saved = store.load().withApiKey("");
        // a "with model" distribution answers at once: its integrated model, until the user chooses another
        this.settings = !saved.isComplete() && models.offers(ModelSettings.Provider.EMBEDDED) ? ModelSettings.embedded() : saved;
    }

    /** Whether this program can give a model of that provider: the integrated one only in a "with model" distribution. */
    public boolean offers(ModelSettings.Provider provider) { return models.offers(provider); }

    /** The model chosen, without its API key. */
    public ModelSettings modelSettings() { return settings.withApiKey(""); }

    public boolean apiKeySet() { return !settings.apiKey().isEmpty(); }

    /** Sets the model to ask: its API key kept in memory, the rest in the store. */
    public synchronized void useModel(ModelSettings chosen) {
        if (!models.offers(chosen.provider())) throw new JTestsException("This JTests carries no integrated model: choose another, or take the \"with model\" version.");
        if (isSiteLogin.test(chosen.model())) throw notASiteLogin();
        String key = keyFor(chosen);
        settings = chosen.withApiKey(key);
        store.save(chosen.withApiKey(""));
    }

    /**
     * The models the provider of these settings serves, to choose from: asked with the key typed, else the one kept for
     * the same provider at the same address.
     */
    public List<String> availableModels(ModelSettings asked) {
        if ((asked.provider() == ModelSettings.Provider.OLLAMA || asked.provider() == ModelSettings.Provider.OPENAI_COMPATIBLE)
                && asked.url().isEmpty()) {
            throw new JTestsException("Give the server's address first.");
        }
        try {
            return models.available(asked.withApiKey(keyFor(asked)));
        } catch (ModelException failed) {
            throw new JTestsException(failed.getMessage());
        }
    }

    /** The model to ask now, as chosen at the time of asking: for Build and the sites' maps, never for the API. */
    LanguageModel model() {
        ModelSettings chosen = settings;
        if (!chosen.isComplete()) throw new JTestsException("Choose a language model first: the integrated one, Ollama on this computer, a server, or Claude.");
        return models.of(chosen);
    }

    /**
     * The key to use with these settings: the one typed, else the one kept for the same provider at the same address —
     * never a site's login, which a browser's password manager may have filled in.
     */
    private String keyFor(ModelSettings asked) {
        if (isSiteLogin.test(asked.apiKey())) throw notASiteLogin();
        ModelSettings current = settings;
        boolean sameService = asked.provider() == current.provider() && asked.url().equals(current.url());
        String kept = isSiteLogin.test(current.apiKey()) ? "" : current.apiKey();
        return asked.apiKey().isEmpty() && sameService ? kept : asked.apiKey();
    }

    private static JTestsException notASiteLogin() {
        return new JTestsException("That is a site's login, not a model or its API key: your browser may have filled it in. Type the model's own.");
    }
}
