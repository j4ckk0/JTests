package org.jtools.jtests.core.port;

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
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import org.jtools.jtests.core.ThisComputer;

/**
 * Which language model JTests asks, as the user set it: none until they choose; an integrated one, which JTests runs
 * itself with llama.cpp — by its file's name, or the first one there when none is named —; a server (Ollama, or any
 * OpenAI-compatible one) by its address and model; or Claude, whose use sends the page's structure, its DOM and
 * screenshots to Anthropic. The API key is kept in memory only, never with the rest
 * ({@link ModelSettingsStore}).
 */
public record ModelSettings(Provider provider, String url, String model, String apiKey) {

    /** The integrated model, the first one there: a with-model distribution's, else the first downloaded or imported. */
    public static ModelSettings embedded() { return new ModelSettings(Provider.EMBEDDED, "", "", ""); }

    /** Where the model runs. */
    public enum Provider {
        NONE,
        /** A GGUF model JTests runs itself with llama.cpp: downloaded, imported, or a with-model distribution's; its file's name as the model. */
        EMBEDDED,
        OLLAMA, OPENAI_COMPATIBLE, CLAUDE;

        /** The name in the JSON of the API: {@code none}, {@code embedded}, {@code ollama}, {@code openai-compatible}, {@code claude}. */
        public String jsonName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }

        public static Optional<Provider> fromJsonName(String name) {
            for (Provider provider : values()) if (provider.jsonName().equals(name)) return Optional.of(provider);
            return Optional.empty();
        }

        /** Whether this provider is a service on the internet, whatever its address: Claude. */
        public boolean isOnlineService() { return this == CLAUDE; }
    }

    /**
     * Whether what the model is sent leaves this computer: for a service on the internet, or a server — Ollama,
     * OpenAI-compatible — at another computer's address (an address that cannot be read, too).
     */
    public boolean leavesThisComputer() {
        return switch (provider) {
            case NONE, EMBEDDED -> false;
            case CLAUDE -> true;
            case OLLAMA, OPENAI_COMPATIBLE -> {
                try {
                    yield !ThisComputer.isHost(URI.create(url).getHost());
                } catch (IllegalArgumentException | NullPointerException unreadable) {
                    yield true;
                }
            }
        };
    }

    /** Ollama's address on this computer, its own default. */
    public static final String OLLAMA_URL = "http://127.0.0.1:11434";
    /** The Claude model the page fills in when the user names none: Anthropic's current default. */
    public static final String CLAUDE_MODEL = "claude-opus-5-5";

    public ModelSettings {
        Objects.requireNonNull(provider, "provider");
        url = Objects.requireNonNullElse(url, "").strip();
        model = Objects.requireNonNullElse(model, "").strip();
        apiKey = Objects.requireNonNullElse(apiKey, "").strip();
    }

    public static ModelSettings none() { return new ModelSettings(Provider.NONE, "", "", ""); }

    /** Whether a model can be asked with these: a provider, its model, its address for a local one. */
    public boolean isComplete() {
        return switch (provider) {
            case NONE -> false;
            case EMBEDDED -> true;
            case OLLAMA, OPENAI_COMPATIBLE -> !url.isEmpty() && !model.isEmpty();
            case CLAUDE -> !model.isEmpty();
        };
    }

    /** The same settings with another API key: the one the page typed, or the one kept in memory. */
    public ModelSettings withApiKey(String key) { return new ModelSettings(provider, url, model, key); }

    @Override
    public String toString() {
        return "ModelSettings[" + provider.jsonName() + ", " + url + ", " + model + (apiKey.isEmpty() ? "" : ", key set") + "]";
    }
}
