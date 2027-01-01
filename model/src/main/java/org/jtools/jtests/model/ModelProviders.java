package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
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

import java.nio.file.Path;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;

import org.jtools.jtests.core.certificate.TrustedCertificates;
import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;

/**
 * The language models JTests can ask, made from the user's settings: an integrated one, Ollama, a server, Claude. The
 * last one made is kept while the settings stay the same — a Claude client holds its own connections, which every step
 * would otherwise open again. The integrated model is one at a time, its server started once: asking for another GGUF
 * stops the one running, and core stops it before its files are replaced or removed. Closed with the program.
 */
public final class ModelProviders implements LanguageModels, AutoCloseable {

    /** The TLS of the models' servers and of Anthropic, with the certificates the user trusts; null, the Java runtime's. */
    private volatile SSLContext serversTls;
    private volatile X509TrustManager servicesTrust;
    private ModelSettings lastSettings;
    private LanguageModel lastModel;
    /** The integrated model asked last, its server running or not. */
    private EmbeddedModel embedded;

    @Override
    public synchronized LanguageModel of(ModelSettings settings) {
        if (!settings.equals(lastSettings)) {
            // the model it replaces lets go of its connections
            if (lastModel instanceof ClaudeModel replaced) replaced.close();
            letGo();
            lastModel = switch (settings.provider()) {
                case OLLAMA -> new OpenAiCompatibleModel("Ollama", settings.url(), settings.model(), settings.apiKey(), OpenAiCompatibleModel.Server.OLLAMA, serversTls);
                case OPENAI_COMPATIBLE -> new OpenAiCompatibleModel("The server", settings.url(), settings.model(), settings.apiKey(), OpenAiCompatibleModel.Server.OTHER, serversTls);
                case CLAUDE -> new ClaudeModel(settings.model(), settings.apiKey(), servicesTrust);
                case EMBEDDED -> throw new IllegalArgumentException("the integrated model is made by integrated(server, model)");
                case NONE -> throw new IllegalArgumentException("no model chosen");
            };
            lastSettings = settings;
        }
        return lastModel;
    }

    /**
     * The certificates trusted, read at each handshake. A change of them forgets the model kept: its connections, open
     * already, were checked before it — the next question opens new ones.
     */
    @Override
    public synchronized void trust(TrustedCertificates certificates) {
        serversTls = TrustedCertificates.context(certificates.forModelServers());
        servicesTrust = certificates.forOnlineServices();
        forgetModel();
        certificates.onChange(this::forgetModel);
    }

    private synchronized void forgetModel() {
        // the client made next would find it in memory, and take it for another program's
        letGo();
        if (lastModel instanceof ClaudeModel replaced) replaced.close();
        lastModel = null;
        lastSettings = null;
    }

    @Override
    public void letGo() {
        LanguageModel last;
        synchronized (this) {
            last = lastModel;
        }
        // on a thread of its own, for a server slow to answer; a model at work is freed by Ollama once its answer is over
        if (last instanceof OpenAiCompatibleModel ollama && ollama.isLoadedByJTests()) Thread.ofVirtual().start(ollama::unload);
    }

    @Override
    public LanguageModel integrated(Path server, IntegratedModel model) {
        EmbeddedModel replaced = null;
        EmbeddedModel asked;
        synchronized (this) {
            if (embedded == null || !embedded.runs(server, model.file())) {
                replaced = embedded;
                embedded = new EmbeddedModel(server, model.file(), model.name());
            }
            asked = embedded;
        }
        // stopped out of the monitor: a stop never waits for an answer under way
        if (replaced != null) replaced.close();
        return asked;
    }

    @Override
    public void stopIntegrated() {
        EmbeddedModel running;
        synchronized (this) {
            running = embedded;
            embedded = null;
        }
        if (running != null) running.close();
    }

    @Override
    public List<String> available(ModelSettings settings) throws ModelException {
        return switch (settings.provider()) {
            case OLLAMA -> OpenAiCompatibleModel.models("Ollama", settings.url(), settings.apiKey(), true, serversTls);
            case OPENAI_COMPATIBLE -> OpenAiCompatibleModel.models("The server", settings.url(), settings.apiKey(), false, serversTls);
            case CLAUDE -> ClaudeModel.models(settings.apiKey(), servicesTrust);
            case NONE, EMBEDDED -> List.of();
        };
    }

    /**
     * The program's end: the Claude client's connections let go, the integrated model's server stopped, an Ollama model
     * JTests loaded unloaded.
     */
    @Override
    public void close() {
        LanguageModel last;
        synchronized (this) {
            last = lastModel;
        }
        if (last instanceof ClaudeModel claude) claude.close();
        if (last instanceof OpenAiCompatibleModel ollama && ollama.isLoadedByJTests()) ollama.unload();
        stopIntegrated();
    }
}
