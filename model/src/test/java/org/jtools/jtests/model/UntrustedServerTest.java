package org.jtools.jtests.model;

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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import org.jtools.jtests.core.certificate.TrustedCertificates;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.LanguageModel.UntrustedCertificate;
import org.jtools.jtests.core.port.ModelSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A model's server over https with a certificate of its own, made by keytool: refused until trusted, as each client trusts. */
class UntrustedServerTest {

    private static final String PASSWORD = "secret";

    @TempDir
    Path temp;
    private HttpsServer server;
    private final AtomicInteger requests = new AtomicInteger();

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    @Test
    void aServerOfASelfSignedCertificateIsRefusedUntilTrusted() throws Exception {
        String url = "https://127.0.0.1:" + serve("CN=not-this-host", "dns:elsewhere.example", OPENAI_MODELS);
        TrustedCertificates certificates = new TrustedCertificates(temp.resolve("certificates"));
        try (ModelProviders providers = new ModelProviders()) {
            providers.trust(certificates);
            ModelSettings settings = new ModelSettings(ModelSettings.Provider.OPENAI_COMPATIBLE, url + "/v1", "", "a-key");
            UntrustedCertificate untrusted = assertThrows(UntrustedCertificate.class, () -> providers.available(settings));
            assertEquals(url, untrusted.server());
            assertTrue(untrusted.getMessage().contains("does not trust"), untrusted.getMessage());
            assertEquals(0, requests.get(), "nothing sent, the key least of all, to a server not trusted");

            ModelSettings chosen = new ModelSettings(ModelSettings.Provider.OPENAI_COMPATIBLE, url, "m", "a-key");
            var kept = providers.of(chosen);
            assertSame(kept, providers.of(chosen));
            certificates.trustServer(url, certificates.show(url).chain().getFirst().sha256());
            assertNotSame(kept, providers.of(chosen), "a change of the certificates trusted makes the model again: its connections were checked before");
            assertEquals(List.of("m"), providers.available(settings));
            assertEquals(1, requests.get());
        }
    }

    /**
     * Claude's client trusts the authorities imported — a company proxy's —, never a server's own certificate: a
     * self-signed one may be an authority, and would vouch for Anthropic's address too.
     */
    @Test
    void claudeTrustsTheAuthoritiesImportedOnly() throws Exception {
        String url = "https://127.0.0.1:" + serve("CN=company-proxy", "ip:127.0.0.1", CLAUDE_MODELS);
        TrustedCertificates certificates = new TrustedCertificates(temp.resolve("certificates"));
        assertThrows(ModelException.class, () -> ClaudeModel.models("a-key", url, certificates.forOnlineServices()));
        certificates.trustServer(url, certificates.show(url).chain().getFirst().sha256());
        assertThrows(ModelException.class, () -> ClaudeModel.models("a-key", url, certificates.forOnlineServices()),
                "a server's own certificate trusted: not by Claude");
        assertEquals(0, requests.get(), "nothing sent, the key least of all, before an authority vouches for the server");

        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(temp.resolve("server.p12"))) {
            keys.load(in, PASSWORD.toCharArray());
        }
        certificates.trustAuthorities("proxy.cer", keys.getCertificate("server").getEncoded());
        assertEquals(List.of("claude-opus-5-5"), ClaudeModel.models("a-key", url, certificates.forOnlineServices()));
        assertTrue(requests.get() > 0);
    }

    private static final String OPENAI_MODELS = "{\"data\":[{\"id\":\"m\"}]}";
    private static final String CLAUDE_MODELS = """
            {"data":[{"type":"model","id":"claude-opus-5-5","display_name":"Claude Opus 5.5","created_at":"2026-01-01T00:00:00Z"}],
             "has_more":false,"first_id":"claude-opus-5-5","last_id":"claude-opus-5-5"}""";

    /** An https server answering its models list, its certificate self-signed by keytool for that subject and those names. */
    private int serve(String subject, String names, String models) throws Exception {
        Path keystore = temp.resolve("server.p12");
        boolean windows = System.getProperty("os.name").toLowerCase().contains("windows");
        Path keytool = Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool");
        Process made = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "server", "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", subject, "-ext", "SAN=" + names, "-validity", "30", "-keystore", keystore.toString(),
                "-storetype", "PKCS12", "-storepass", PASSWORD, "-keypass", PASSWORD).redirectErrorStream(true).start();
        String said = new String(made.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(made.waitFor(60, TimeUnit.SECONDS) && made.exitValue() == 0, "keytool: " + said);
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystore)) {
            keys.load(in, PASSWORD.toCharArray());
        }
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, PASSWORD.toCharArray());
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(managers.getKeyManagers(), null, null);
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/v1/models", exchange -> {
            requests.incrementAndGet();
            byte[] answer = models.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        return server.getAddress().getPort();
    }
}
