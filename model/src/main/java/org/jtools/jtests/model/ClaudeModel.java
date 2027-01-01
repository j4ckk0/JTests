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

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.net.ssl.X509TrustManager;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.CredentialResolutionException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.messages.BetaBase64ImageSource;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaImageBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.models.ModelInfo;

import org.jtools.jtests.core.certificate.TrustedCertificates;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;

/**
 * Claude, through Anthropic's Java SDK: what it is asked — the page's structure, its DOM, a screenshot — leaves this
 * computer for Anthropic, which the page tells the user before they choose it. The key is the one the user typed,
 * else the SDK's own (ANTHROPIC_API_KEY, or a profile of {@code ant auth login}). For the models that can decline a
 * request, a refusal falls back server-side to another model ({@code fallbacks: "default"}); a refusal that stands is
 * said as such.
 */
public final class ClaudeModel implements LanguageModel, AutoCloseable {

    /** A step is a short JSON object, an analysis a few paragraphs: far below this. */
    static final long MAX_TOKENS = 16_000;
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    /** The models that take server-side fallbacks on a refusal. */
    static final Set<String> WITH_FALLBACKS = Set.of("claude-fable-5-2", "claude-fable-5-1", "claude-opus-5-5", "claude-opus-5", "claude-sonnet-5-5");

    private final String model;
    private final String apiKey;
    private final String baseUrl;
    /** The certificates trusted beyond the Java runtime's: a company proxy's authority; null, the runtime's alone. */
    private final X509TrustManager trust;
    private AnthropicClient client;

    public ClaudeModel(String model, String apiKey, X509TrustManager trust) {
        this(model, apiKey, null, trust);
    }

    /** {@code baseUrl}: another address than Anthropic's, for the tests; null for Anthropic's. */
    ClaudeModel(String model, String apiKey, String baseUrl, X509TrustManager trust) {
        this.model = model;
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.trust = trust;
    }

    /** The client, made at the first question: without credentials the SDK refuses to make one, which the user is told. */
    private synchronized AnthropicClient client() {
        if (client == null) client = newClient(apiKey, baseUrl, trust);
        return client;
    }

    private static AnthropicClient newClient(String apiKey, String baseUrl, X509TrustManager trust) {
        AnthropicOkHttpClient.Builder builder = apiKey.isEmpty() ? AnthropicOkHttpClient.builder().fromEnv() : AnthropicOkHttpClient.builder().apiKey(apiKey);
        if (baseUrl != null) builder.baseUrl(baseUrl);
        if (trust != null) builder.sslSocketFactory(TrustedCertificates.context(trust).getSocketFactory()).trustManager(trust);
        return builder.build();
    }

    /** The Claude models this key may use, by id, sorted: Anthropic's Models API. Only the key goes to Anthropic. */
    static List<String> models(String apiKey, X509TrustManager trust) throws ModelException {
        return models(apiKey, null, trust);
    }

    static List<String> models(String apiKey, String baseUrl, X509TrustManager trust) throws ModelException {
        AnthropicClient listing;
        try {
            listing = newClient(apiKey, baseUrl, trust);
        } catch (NoCredentialsException | CredentialResolutionException noKey) {
            throw new ModelException("Claude needs an API key to list its models: type it, or set ANTHROPIC_API_KEY.", noKey);
        }
        try {
            return listing.models().list().autoPager().stream().map(ModelInfo::id).sorted().toList();
        } catch (UnauthorizedException | PermissionDeniedException refused) {
            throw new ModelException("Anthropic refused the API key: check it.");
        } catch (AnthropicServiceException failed) {
            throw new ModelException("Anthropic answered HTTP " + failed.statusCode() + ": " + failed.getMessage());
        } catch (AnthropicIoException unreachable) {
            throw new ModelException("Anthropic could not be reached: " + unreachable.getMessage());
        } catch (NoCredentialsException | CredentialResolutionException noKey) {
            throw new ModelException("Claude needs an API key to list its models: type it, or set ANTHROPIC_API_KEY.", noKey);
        } catch (AnthropicException failed) {
            throw new ModelException("Claude's models could not be listed: " + failed.getMessage(), failed);
        } finally {
            listing.close();
        }
    }

    @Override
    public String answer(ModelRequest request) throws ModelException {
        List<BetaContentBlockParam> content = new ArrayList<>();
        if (request.hasScreenshot()) {
            content.add(BetaContentBlockParam.ofImage(BetaImageBlockParam.builder().source(BetaBase64ImageSource.builder()
                    .mediaType(BetaBase64ImageSource.MediaType.IMAGE_PNG)
                    .data(Base64.getEncoder().encodeToString(request.screenshotPng())).build()).build()));
        }
        content.add(BetaContentBlockParam.ofText(request.question()));
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .system(request.system())
                .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
                .addUserMessageOfContentBlockParams(content);
        if (WITH_FALLBACKS.contains(model)) {
            params.addBeta(FALLBACK_BETA).putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        BetaMessage message;
        try {
            message = client().beta().messages().create(params.build());
        } catch (UnauthorizedException | PermissionDeniedException refused) {
            throw new ModelException("Anthropic refused the API key: check it in Language model.");
        } catch (NotFoundException unknown) {
            throw new ModelException("Anthropic has no model \"" + model + "\".");
        } catch (RateLimitException tooMany) {
            throw new ModelException("Anthropic's rate limit is reached: try again in a moment.");
        } catch (AnthropicServiceException failed) {
            throw new ModelException("Anthropic answered HTTP " + failed.statusCode() + ": " + failed.getMessage());
        } catch (AnthropicIoException unreachable) {
            throw new ModelException("Anthropic could not be reached: " + unreachable.getMessage());
        } catch (NoCredentialsException | CredentialResolutionException noKey) {
            throw new ModelException("Claude needs an API key: type it in Language model, or set ANTHROPIC_API_KEY.", noKey);
        } catch (AnthropicException failed) {
            throw new ModelException("Claude could not be asked: " + failed.getMessage(), failed);
        }
        if (message.stopReason().filter(BetaStopReason.REFUSAL::equals).isPresent()) {
            String why = message.stopDetails().flatMap(details -> details.explanation()).orElse("no reason given");
            throw new ModelException("Claude declined to answer: " + why);
        }
        return message.content().stream().flatMap(block -> block.text().stream()).map(text -> text.text())
                .collect(Collectors.joining());
    }

    @Override
    public String describe() { return "Claude " + model; }

    /** Lets go of the client's connections and threads. */
    @Override
    public synchronized void close() {
        if (client != null) client.close();
        client = null;
    }
}
