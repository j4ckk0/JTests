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

/**
 * Where the model settings outlive the program — the user's preferences, for the program; memory, for the tests.
 * The API key is never stored: {@link #save} receives settings without it.
 */
public interface ModelSettingsStore {

    ModelSettings load();

    void save(ModelSettings settingsWithoutKey);

    /** Whether the user let documents be sent to a model not on this computer — asked once, before the first. */
    boolean documentsMaySend();

    void letDocumentsSend(boolean allowed);

    /** A store in memory only, lost with the program: the tests'. */
    static ModelSettingsStore inMemory() {
        return new ModelSettingsStore() {
            private ModelSettings kept = ModelSettings.none();
            private boolean documents;

            @Override
            public ModelSettings load() { return kept; }

            @Override
            public void save(ModelSettings settings) { kept = settings; }

            @Override
            public boolean documentsMaySend() { return documents; }

            @Override
            public void letDocumentsSend(boolean allowed) { documents = allowed; }
        };
    }
}
