package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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

import static org.jtools.jtests.api.ApiBodies.text;

import java.util.Locale;
import java.util.Map;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Catalogue;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.ModelChoice;
import org.jtools.jtests.core.certificate.UntrustedServer;
import org.jtools.jtests.core.integrated.ImportableFiles;
import org.jtools.jtests.core.integrated.IntegratedModels;
import org.jtools.jtests.core.integrated.ModelInstall;
import org.jtools.jtests.core.port.ModelSettings;

/**
 * JTests's HTTP API: each endpoint reads the request, asks {@link JTests}, and turns its answer into JSON — a
 * translation and nothing more: a rule found here belongs in core. Build's endpoints are {@link BuildApi}'s, the
 * workbench's {@link WorkbenchApi}'s, the Demos view's {@link DemosApi}'s, FFmpeg's {@link FfmpegApi}'s, the monkey
 * test's {@link VariantsApi}'s, the suites from documents' {@link DocumentsApi}'s, the tests proposed from a site's map
 * {@link ProposedApi}'s, the certificates trusted {@link CertificatesApi}'s, the language model's here (a model to
 * import named by its path on this computer, never sent); their TypeScript mirror is frontend/src/app/api.service.ts. A
 * refusal is {"error"} with 409 (not now) or 400 (malformed). The credentials come in, and never go out; nor does the
 * API key.
 */
public final class JTestsApi {

    public static final String MODEL = WebServer.API + "/model";
    public static final String MODELS_AVAILABLE = WebServer.API + "/model/available";
    public static final String INTEGRATED = WebServer.API + "/model/integrated";
    public static final String INTEGRATED_IMPORT = INTEGRATED + "/import";
    public static final String INTEGRATED_IMPORT_CANCEL = INTEGRATED + "/import/cancel";
    public static final String INTEGRATED_REMOVE = INTEGRATED + "/remove";
    public static final String INTEGRATED_FILES = INTEGRATED + "/files";
    public static final String INTEGRATED_DOWNLOAD = INTEGRATED + "/download";

    /**
     * The page's texts, in English and in French (texts.properties, texts_fr.properties beside this class): sent to the
     * page by the framework (/api/texts), in the language chosen in Settings ▸ Language, else the browser's. Core answers
     * facts; the page's words are here, the chat's sentences in core ({@code Said}).
     */
    public static final Catalogue TEXTS = Catalogue.load(JTestsApi.class, "org.jtools.jtests.api.texts", Locale.ENGLISH, Locale.FRENCH);

    private JTestsApi() {}

    /**
     * Registers the endpoints on the server, answered by the application. The server is the one that serves the page:
     * its port, which it knows from its start on, before any request, tells JTests itself from a site under test.
     */
    public static WebServer endpoints(WebServer server, JTests application) {
        application.workbench().ownAddress().servedOn(server::port);
        BuildApi.endpoints(server, application);
        WorkbenchApi.endpoints(server, application);
        DemosApi.endpoints(server, application);
        FfmpegApi.endpoints(server, application);
        VariantsApi.endpoints(server, application);
        DocumentsApi.endpoints(server, application);
        ProposedApi.endpoints(server, application);
        CertificatesApi.endpoints(server, application);
        ModelChoice modelChoice = application.modelChoice();
        IntegratedModels integrated = modelChoice.integrated();
        SaidRoutes.on(server)
                .get(MODEL, ex -> model(modelChoice))
                .post(MODEL, ex -> {
                    modelChoice.useModel(modelSettings(ex.jsonObject()));
                    return model(modelChoice);
                })
                .post(MODELS_AVAILABLE, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    // the page asking on its own is told to wait for a click when the key would leave this computer
                    try {
                        return modelChoice.availableModels(modelSettings(body), Boolean.TRUE.equals(body.get("unasked")))
                                .<Map<String, Object>>map(models -> Map.of("models", models))
                                .orElse(Map.of("askFirst", true));
                    } catch (UntrustedServer untrusted) {
                        // the page offers to see the certificate: the server named beside the reason
                        return Map.of("untrusted", untrusted.origin(), "error", untrusted.said().in(ex.language()));
                    }
                })
                .get(INTEGRATED, ex -> integrated(modelChoice))
                .post(INTEGRATED_IMPORT, ex -> importState(integrated.startImport(text(ex.jsonObject(), "path"))))
                .post(INTEGRATED_IMPORT_CANCEL, ex -> importState(integrated.cancelImport()))
                .post(INTEGRATED_DOWNLOAD, ex -> importState(integrated.startDownload(text(ex.jsonObject(), "file"))))
                .post(INTEGRATED_REMOVE, ex -> {
                    modelChoice.removeIntegrated(text(ex.jsonObject(), "name"));
                    return integrated(modelChoice);
                })
                .get(INTEGRATED_FILES, ex -> files(integrated.browse(ex.query("folder", ""))));
        // a refusal JTests says outside these routes: its English
        return server.refuse(JTestsException.class, 409);
    }

    static Map<String, Object> model(ModelChoice modelChoice) {
        ModelSettings model = modelChoice.modelSettings();
        Map<String, Object> out = Json.obj();
        out.put("provider", model.provider().jsonName());
        out.put("url", model.url());
        out.put("model", model.model());
        out.put("remote", model.provider().isOnlineService());
        out.put("apiKeySet", modelChoice.apiKeySet());
        out.put("ready", modelChoice.ready());
        out.put("embedded", modelChoice.offers(ModelSettings.Provider.EMBEDDED));
        // what the page offers when the user picks a provider
        out.put("ollamaUrl", ModelSettings.OLLAMA_URL);
        out.put("claudeModel", ModelSettings.CLAUDE_MODEL);
        return out;
    }

    /**
     * The integrated models: where they are imported, llama.cpp's build there and the archive to import (its name, its
     * release's page, the size a download would fetch too), the models JTests downloads, each model there —
     * {@code carried} by a with-model distribution, else imported; its {@code licence}'s path, empty for a file of the
     * user's own —, the one chosen, and the import under way or the last one.
     */
    static Map<String, Object> integrated(ModelChoice modelChoice) {
        IntegratedModels integrated = modelChoice.integrated();
        Map<String, Object> out = Json.obj();
        out.put("folder", integrated.folder().toString());
        out.put("server", integrated.server().isPresent());
        out.put("llamaCpp", integrated.installedPack().map(pack -> pack.llamaCpp().build()).orElse(""));
        out.put("llamaCppArchive", integrated.llamaCppArchive());
        out.put("llamaCppPage", integrated.llamaCppPage());
        out.put("llamaCppToDownload", integrated.llamaCppToDownload());
        out.put("downloadable", integrated.downloadable().stream().map(model -> {
            Map<String, Object> one = Json.obj();
            one.put("name", model.name());
            one.put("file", model.file());
            one.put("size", model.size());
            one.put("licence", model.licence());
            one.put("source", model.source());
            one.put("needs", model.needs());
            return one;
        }).toList());
        out.put("runnable", integrated.runnable());
        out.put("chosen", modelChoice.chosenIntegrated());
        out.put("models", integrated.models().stream().map(model -> {
            Map<String, Object> one = Json.obj();
            one.put("name", model.name());
            one.put("size", model.size());
            one.put("licence", model.licence() == null ? "" : model.licence().toString());
            one.put("carried", model.carried());
            return one;
        }).toList());
        out.put("importing", importState(integrated.importState()));
        return out;
    }

    static Map<String, Object> importState(ModelInstall.State state) {
        Map<String, Object> out = Json.obj();
        out.put("status", state.status().jsonName());
        out.put("file", state.file());
        out.put("kind", state.kind() == null ? "" : state.kind().jsonName());
        out.put("step", state.step());
        out.put("done", state.done());
        out.put("total", state.total());
        out.put("message", state.message());
        out.put("model", state.model());
        return out;
    }

    static Map<String, Object> files(ImportableFiles.Listing listing) {
        Map<String, Object> out = Json.obj();
        out.put("folder", listing.folder());
        out.put("parent", listing.parent());
        out.put("roots", listing.roots());
        out.put("folders", listing.folders().stream().map(folder -> Map.of("name", folder.name(), "path", folder.path())).toList());
        out.put("files", listing.files().stream().map(file -> {
            Map<String, Object> one = Json.obj();
            one.put("name", file.name());
            one.put("path", file.path());
            one.put("size", file.size());
            one.put("kind", file.kind().jsonName());
            return one;
        }).toList());
        return out;
    }

    static ModelSettings modelSettings(Map<String, Object> body) {
        ModelSettings.Provider provider = ModelSettings.Provider.fromJsonName(text(body, "provider"))
                .orElseThrow(() -> new IllegalArgumentException("provider: none, embedded, ollama, openai-compatible or claude"));
        return new ModelSettings(provider, text(body, "url"), text(body, "model"), text(body, "apiKey"));
    }
}
