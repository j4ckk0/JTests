package org.jtools.jtests.api;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.certificate.CertificateFacts;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The certificates' routes, and a model's server refused for its certificate named beside the reason. */
class CertificatesApiTest {

    private final HttpClient http = HttpClient.newHttpClient();
    private WebServer server;

    @BeforeEach
    void start(@TempDir Path folder) throws Exception {
        // the server lists its models only once its certificate is trusted: here, never
        LanguageModels untrusting = new LanguageModels() {
            @Override
            public LanguageModel of(ModelSettings settings) { throw new AssertionError("no model is asked"); }

            @Override
            public List<String> available(ModelSettings settings) throws LanguageModel.ModelException {
                throw new LanguageModel.UntrustedCertificate("not trusted", "https://llm.example:8443", null);
            }
        };
        JTests application = new JTests(visible -> { throw new BrowserException("no browser in this test"); }, untrusting,
                ModelSettingsStore.inMemory(), new Workbench(new Workspace(folder.resolve("workspace")), new JTestsApiTest.NoExecutor(), Map::of));
        server = JTestsApi.endpoints(new WebServer(), application).start("127.0.0.1", 0);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void aServerRefusedForItsCertificateIsNamedBesideTheReason() throws Exception {
        HttpResponse<String> french = send(JTestsApi.MODELS_AVAILABLE, "{\"provider\":\"openai-compatible\",\"url\":\"https://llm.example:8443/v1\"}", "fr");
        assertEquals(200, french.statusCode(), french.body());
        Map<?, ?> answer = (Map<?, ?>) Json.parse(french.body());
        assertEquals("https://llm.example:8443", answer.get("untrusted"));
        assertTrue(String.valueOf(answer.get("error")).contains("ne fait pas confiance"), french.body());
    }

    @Test
    void readsATrustedFileThenTrustsItsAuthoritiesUntilRemoved() throws Exception {
        assertEquals(Map.of("certificates", List.of()), json(CertificatesApi.CERTIFICATES, null));
        X509Certificate authority = aRuntimeAuthority();
        byte[] pem = ("-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder().encodeToString(authority.getEncoded())
                + "\n-----END CERTIFICATE-----\n").getBytes(StandardCharsets.US_ASCII);
        String sha256 = CertificateFacts.sha256(authority);

        Map<?, ?> read = (Map<?, ?>) Json.parse(sendFile(CertificatesApi.READ + "?file=company.pem", pem).body());
        Map<?, ?> facts = (Map<?, ?>) ((List<?>) read.get("certificates")).getFirst();
        assertEquals(sha256, facts.get("sha256"));
        assertEquals(authority.getSubjectX500Principal().getName(), facts.get("subject"));
        assertEquals(Map.of("certificates", List.of()), json(CertificatesApi.CERTIFICATES, null), "read, not trusted yet");

        Map<?, ?> imported = (Map<?, ?>) Json.parse(sendFile(CertificatesApi.IMPORT + "?file=company.pem", pem).body());
        Map<?, ?> trusted = (Map<?, ?>) ((List<?>) imported.get("certificates")).getFirst();
        assertEquals(List.of("company.pem", "", sha256), List.of(trusted.get("file"), trusted.get("server"), trusted.get("sha256")));

        assertEquals(Map.of("certificates", List.of()), json(CertificatesApi.REMOVE, "{\"sha256\":\"" + sha256 + "\"}"));
        HttpResponse<String> notACertificate = sendFile(CertificatesApi.READ + "?file=notes.txt", "hello".getBytes(StandardCharsets.US_ASCII));
        assertEquals(409, notACertificate.statusCode());
        assertTrue(notACertificate.body().contains("notes.txt holds no certificate"), notACertificate.body());
        HttpResponse<String> plain = send(CertificatesApi.SERVER, "{\"url\":\"http://127.0.0.1:11434\"}", "en");
        assertEquals(409, plain.statusCode());
        assertTrue(plain.body().contains("is not an https address"), plain.body());
    }

    /** One of the Java runtime's own authorities: a certificate file to send, made by no one here. */
    private static X509Certificate aRuntimeAuthority() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        return ((X509TrustManager) factory.getTrustManagers()[0]).getAcceptedIssuers()[0];
    }

    private Object json(String path, String jsonBody) throws Exception {
        HttpResponse<String> response = send(path, jsonBody, "en");
        assertEquals(200, response.statusCode(), response.body());
        return Json.parse(response.body());
    }

    private HttpResponse<String> send(String path, String jsonBody, String language) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(server.url() + path.substring(1))).header("Accept-Language", language);
        if (jsonBody != null) request.POST(HttpRequest.BodyPublishers.ofString(jsonBody)).header("Content-Type", "application/json");
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> sendFile(String path, byte[] file) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(server.url() + path.substring(1))).POST(HttpRequest.BodyPublishers.ofByteArray(file))
                .header("Content-Type", "application/octet-stream").build(), HttpResponse.BodyHandlers.ofString());
    }
}
