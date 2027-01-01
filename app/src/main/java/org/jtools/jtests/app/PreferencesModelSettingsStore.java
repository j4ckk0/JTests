package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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

import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;

/**
 * The model settings in the user's preferences (java.util.prefs: the node {@code org/jtools/jtests/model}, or the
 * one the system property {@value #NODE_PROPERTY} names — the tests'): provider, address, model, and whether documents
 * may be sent to a model not on this computer. Never the API key, which JTests keeps in memory.
 */
final class PreferencesModelSettingsStore implements ModelSettingsStore {

    static final String NODE_PROPERTY = "jtests.model.preferences";
    private static final String PROVIDER = "provider", URL = "url", MODEL = "model", DOCUMENTS_MAY_SEND = "documentsMaySend";

    private final Preferences node = Preferences.userRoot().node(System.getProperty(NODE_PROPERTY, "org/jtools/jtests/model"));

    @Override
    public ModelSettings load() {
        ModelSettings.Provider provider = ModelSettings.Provider.fromJsonName(node.get(PROVIDER, "")).orElse(ModelSettings.Provider.NONE);
        return new ModelSettings(provider, node.get(URL, ""), node.get(MODEL, ""), "");
    }

    @Override
    public boolean documentsMaySend() { return node.getBoolean(DOCUMENTS_MAY_SEND, false); }

    @Override
    public void letDocumentsSend(boolean allowed) {
        node.putBoolean(DOCUMENTS_MAY_SEND, allowed);
        flush();
    }

    @Override
    public void save(ModelSettings settings) {
        node.put(PROVIDER, settings.provider().jsonName());
        node.put(URL, settings.url());
        node.put(MODEL, settings.model());
        flush();
    }

    private void flush() {
        try {
            node.flush();
        } catch (BackingStoreException unsaved) {
            // the settings hold for this run; the next one asks again
        }
    }
}
