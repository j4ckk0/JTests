package org.jtools.jtests.core;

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
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.certificate.UntrustedServer;
import org.jtools.jtests.core.integrated.IntegratedModels;
import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;

/**
 * The language model the user chose, for Build and the sites' maps to ask. Its settings are kept in the store, its
 * API key in memory only — the one typed, else the one set before for the same provider at the same address, never
 * sent to another. A site's login is refused as a model or a key: a browser's password manager may fill it in, and
 * the model would receive it. The integrated models ({@link IntegratedModels}) — downloaded, imported or a with-model
 * distribution's — are chosen by name and removed through here, so that a removed model is no longer the one chosen.
 */
public final class ModelChoice {

    /** A model's size in its name: "1.7b", "-7B-", "3b". */
    private static final Pattern SIZE_IN_NAME = Pattern.compile("(?i)(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*b(?![a-z])");
    /** Below this many billion parameters a model is small: it leaves out actions a test needs. */
    private static final double SMALL_BELOW_BILLIONS = 7;

    private final LanguageModels models;
    private final ModelSettingsStore store;
    /** Whether a text is a site's login given this session: one that must never reach a model. */
    private final Predicate<String> isSiteLogin;
    private final IntegratedModels integrated;
    private volatile ModelSettings settings;

    ModelChoice(LanguageModels models, ModelSettingsStore store, Predicate<String> isSiteLogin, IntegratedModels integrated) {
        this.models = models;
        this.store = store;
        this.isSiteLogin = isSiteLogin;
        this.integrated = integrated;
        // the files of the model running are never replaced nor removed under it
        integrated.whenChanging(models::stopIntegrated);
        ModelSettings saved = store.load().withApiKey("");
        // a JTests that can run an integrated model answers at once: with it, until the user chooses another
        this.settings = !saved.isComplete() && integrated.runnable() ? ModelSettings.embedded() : saved;
    }

    /** Whether this program can give a model of that provider: the integrated one once a model and llama.cpp are there. */
    public boolean offers(ModelSettings.Provider provider) {
        return provider != ModelSettings.Provider.EMBEDDED || integrated.runnable();
    }

    /** The integrated models: those JTests can run, their import, the chooser's folders. */
    public IntegratedModels integrated() { return integrated; }

    /** The integrated model chosen, by its name — the first one there when the choice names none —; empty when another provider is. */
    public String chosenIntegrated() {
        ModelSettings chosen = settings;
        if (chosen.provider() != ModelSettings.Provider.EMBEDDED) return "";
        try {
            return integrated.resolve(chosen.model()).name();
        } catch (JTestsException gone) {
            return "";
        }
    }

    /** The model chosen, without its API key. */
    public ModelSettings modelSettings() { return settings.withApiKey(""); }

    /**
     * Whether the model chosen is a small one — fewer than 7 billion parameters, as its name says (qwen3:1.7b,
     * Qwen3-1.7B-Q8_0.gguf) —: a name that says no size is not small.
     */
    public boolean isSmall() {
        ModelSettings chosen = modelSettings();
        String name = switch (chosen.provider()) {
            case EMBEDDED -> chosenIntegrated();
            case OLLAMA, OPENAI_COMPATIBLE -> chosen.model();
            default -> "";
        };
        Matcher size = SIZE_IN_NAME.matcher(name);
        return size.find() && Double.parseDouble(size.group(1)) < SMALL_BELOW_BILLIONS;
    }

    public boolean apiKeySet() { return !settings.apiKey().isEmpty(); }

    /** Whether the model chosen can be asked: its settings complete, and for an integrated one, llama.cpp and a model there. */
    public boolean ready() {
        ModelSettings chosen = settings;
        return chosen.isComplete() && offers(chosen.provider());
    }

    /** Sets the model to ask: its API key kept in memory, the rest in the store. */
    public synchronized void useModel(ModelSettings chosen) {
        if (chosen.provider() == ModelSettings.Provider.EMBEDDED) {
            if (integrated.server().isEmpty()) {
                throw new JTestsException(Said.of("languageModel.noIntegrated"));
            }
            integrated.resolve(chosen.model());
        }
        if (isSiteLogin.test(chosen.model())) throw notASiteLogin();
        String key = keyFor(chosen);
        ModelSettings before = settings;
        // the integrated model left lets go of its memory, gigabytes of it
        if (before.provider() == ModelSettings.Provider.EMBEDDED
                && !(chosen.provider() == ModelSettings.Provider.EMBEDDED && chosen.model().equals(before.model()))) {
            models.stopIntegrated();
        }
        if (!before.withApiKey("").equals(chosen.withApiKey(""))) models.letGo();
        settings = chosen.withApiKey(key);
        store.save(chosen.withApiKey(""));
    }

    /**
     * Removes a downloaded or imported integrated model ({@link IntegratedModels#remove}); when it was the one chosen,
     * the choice is the first integrated model left, or none.
     */
    public synchronized void removeIntegrated(String name) {
        boolean chosen = chosenIntegrated().equals(name);
        integrated.remove(name);
        if (chosen) {
            settings = integrated.runnable() ? ModelSettings.embedded() : ModelSettings.none();
            store.save(settings);
        }
    }

    /**
     * The models the provider of these settings serves, to choose from: asked with the key typed, else the one kept for
     * the same provider at the same address. {@code unasked}, when the page asks on its own, not the user: then only a
     * server on this computer is asked — the key goes nowhere else without a click —, and none when it would.
     */
    public Optional<List<String>> availableModels(ModelSettings asked, boolean unasked) {
        if (unasked && !mayAskUnasked(asked)) return Optional.empty();
        return Optional.of(availableModels(asked));
    }

    /** Whether the page may list a provider's models without the user's click: Ollama or a server on this computer. */
    static boolean mayAskUnasked(ModelSettings asked) {
        if (asked.provider() != ModelSettings.Provider.OLLAMA && asked.provider() != ModelSettings.Provider.OPENAI_COMPATIBLE) return false;
        try {
            return ThisComputer.isHost(URI.create(asked.url().strip()).getHost());
        } catch (IllegalArgumentException notAnAddress) {
            return false;
        }
    }

    /** The models the provider of these settings serves, the user having asked. */
    public List<String> availableModels(ModelSettings asked) {
        if ((asked.provider() == ModelSettings.Provider.OLLAMA || asked.provider() == ModelSettings.Provider.OPENAI_COMPATIBLE)
                && asked.url().isEmpty()) {
            throw new JTestsException(Said.of("modelChoice.addressFirst"));
        }
        try {
            return models.available(asked.withApiKey(keyFor(asked)));
        } catch (LanguageModel.UntrustedCertificate untrusted) {
            throw new UntrustedServer(untrusted.server());
        } catch (ModelException failed) {
            throw new JTestsException(failed.getMessage());
        }
    }

    /** The model to ask now, as chosen at the time of asking: for Build and the sites' maps, never for the API. */
    LanguageModel model() {
        ModelSettings chosen = settings;
        if (!chosen.isComplete()) throw new JTestsException(Said.of("languageModel.chooseFirst"));
        if (chosen.provider() == ModelSettings.Provider.EMBEDDED) {
            IntegratedModel model = integrated.resolve(chosen.model());
            Path server = integrated.server().orElseThrow(() -> new JTestsException(
                    "llama.cpp, which runs the integrated model, is not there any more: import it again (File ▸ Import a model…)."));
            return models.integrated(server, model);
        }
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
        return new JTestsException(Said.of("modelChoice.siteLoginGiven"));
    }
}
