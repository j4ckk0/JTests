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

import org.jtools.jtests.core.guide.GuideSession;
import org.jtools.jtests.core.port.GuidedBrowser;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.Workbench;

/**
 * JTests: the one entry point to its business, for the server as for any other Java program. The language model the
 * user chose; the chat that writes a test in a browser ({@link GuideSession}); the sites, tests, suites and runs
 * ({@link Workbench}); and what joins them — the chat opened on a site with its login, its guide saved as a test of it.
 */
public final class JTests {

    /** The application's name, as the page and the console show it. */
    public static final String NAME = "JTests";

    private final LanguageModels models;
    private final ModelSettingsStore settingsStore;
    private final GuideSession guide;
    private final Workbench workbench;
    private volatile ModelSettings modelSettings;

    public JTests(GuidedBrowser.Launcher browsers, LanguageModels models, ModelSettingsStore settingsStore, Workbench workbench) {
        this.models = models;
        this.settingsStore = settingsStore;
        ModelSettings saved = settingsStore.load().withApiKey("");
        // a "with model" distribution answers at once: its integrated model, until the user chooses another
        this.modelSettings = !saved.isComplete() && models.offers(ModelSettings.Provider.EMBEDDED) ? ModelSettings.embedded() : saved;
        this.guide = new GuideSession(browsers, this::model);
        this.workbench = workbench;
    }

    public GuideSession guide() { return guide; }

    public Workbench workbench() { return workbench; }

    /** Whether this program can give a model of that provider: the integrated one only in a "with model" distribution. */
    public boolean offers(ModelSettings.Provider provider) { return models.offers(provider); }

    /** The model chosen, without its API key. */
    public ModelSettings modelSettings() { return modelSettings.withApiKey(""); }

    public boolean apiKeySet() { return !modelSettings.apiKey().isEmpty(); }

    /**
     * Sets the model to ask. Its API key is kept in memory — the one typed, else the one set before for the same
     * provider at the same address, never sent to another — and the rest in the store. A site's login is refused as a
     * model or a key: a browser's password manager fills it into this form, and the model would receive it.
     */
    public synchronized void useModel(ModelSettings settings) {
        if (!models.offers(settings.provider())) throw new JTestsException("This JTests carries no integrated model: choose another, or take the \"with model\" version.");
        Sites sites = workbench.sites();
        if (sites.isLogin(settings.model()) || sites.isLogin(settings.apiKey())) {
            throw new JTestsException("That is a site's login, not a model or its API key: your browser may have filled it in. Type the model's own.");
        }
        boolean sameService = settings.provider() == modelSettings.provider() && settings.url().equals(modelSettings.url());
        String kept = sites.isLogin(modelSettings.apiKey()) ? "" : modelSettings.apiKey();
        String key = settings.apiKey().isEmpty() && sameService ? kept : settings.apiKey();
        modelSettings = settings.withApiKey(key);
        settingsStore.save(settings.withApiKey(""));
    }

    /** Opens the chat's browser on a site, logged in with the login given for it this session, if any. */
    public GuideSession.State connect(String siteId) {
        Site site = workbench.sites().require(siteId);
        return guide.connect(site.id(), site.url(), workbench.sites().login(siteId));
    }

    /** Saves the chat's guide as a test of its site, under that class name. */
    public SavedTest saveGuide(String className) {
        GuideSession.GuideToSave guide = this.guide.guideToSave(className);
        if (guide.siteId().isEmpty()) throw new JTestsException("Open a site in the chat first.");
        return workbench.library().saveTest(guide.siteId(), guide.test());
    }

    /** The program's end: the chat's browser closed, a run under way stopped. */
    public void close() {
        workbench.close();
        guide.close();
    }

    private LanguageModel model() {
        ModelSettings settings = modelSettings;
        if (!settings.isComplete()) throw new JTestsException("Choose a language model first: the integrated one, Ollama on this computer, a server, or Claude.");
        return models.of(settings);
    }
}
