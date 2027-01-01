package org.jtools.jtests.core.certificate;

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.X509TrustManager;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The certificates trusted, against real TLS handshakes: an https server on this computer, its certificates made by
 * the Java runtime's {@code keytool} — a self-signed one made for another host, as a model's server often has.
 */
class TrustedCertificatesTest {

    private static final String PASSWORD = "secret";

    @TempDir
    Path temp;
    private final List<HttpsServer> servers = new ArrayList<>();
    private final AtomicInteger requests = new AtomicInteger();

    @AfterEach
    void stop() {
        servers.forEach(server -> server.stop(0));
    }

    @Test
    void aServersOwnCertificateIsTrustedOnceSeenThenFromThatServerOnly() throws Exception {
        Path elsewhere = keystore("elsewhere", "CN=not-this-host", "dns:elsewhere.example");
        int port = serve(elsewhere, 0);
        String url = "https://127.0.0.1:" + port;
        TrustedCertificates trusted = new TrustedCertificates(temp.resolve("certificates"));
        HttpClient client = client(trusted.forModelServers());

        assertRefusedForItsCertificate(client, url);
        TrustedCertificates.Shown shown = trusted.show(url + "/v1");
        CertificateFacts facts = shown.chain().getFirst();
        assertEquals(url, shown.origin());
        assertEquals(CertificateFacts.sha256(certificate(elsewhere)), facts.sha256());
        assertEquals("CN=not-this-host", facts.subject());
        assertEquals(List.of("elsewhere.example"), facts.names());
        assertTrue(facts.selfSigned());
        assertFalse(facts.expired());
        assertEquals(0, requests.get(), "seeing the certificate sends the server nothing");

        String other = CertificateFacts.sha256(certificate(keystore("other", "CN=other", "dns:other.example")));
        JTestsException changed = assertThrows(JTestsException.class, () -> trusted.trustServer(url, other));
        assertEquals("certificates.changed", changed.said().key());
        // the fingerprint as a user may paste it
        trusted.trustServer(url, facts.sha256().replace(":", "").toLowerCase());

        assertEquals(200, client.send(get(url), HttpResponse.BodyHandlers.ofString()).statusCode(), "a client made before trusts it now");
        assertEquals(1, requests.get());
        int samePictureElsewhere = serve(elsewhere, 0);
        assertRefusedForItsCertificate(client, "https://127.0.0.1:" + samePictureElsewhere);
        assertRefusedForItsCertificate(client(trusted.forOnlineServices()), url);

        List<TrustedCertificates.Trusted> kept = new TrustedCertificates(temp.resolve("certificates")).list();
        assertEquals(1, kept.size());
        assertEquals(url, kept.getFirst().server());
        assertEquals(facts.sha256(), kept.getFirst().facts().sha256());

        AtomicInteger told = new AtomicInteger();
        trusted.onChange(told::incrementAndGet);
        trusted.remove(facts.sha256());
        assertEquals(1, told.get(), "whoever holds a connection is told: an open one had its handshake already");
        assertRefusedForItsCertificate(client(trusted.forModelServers()), url);
        assertTrue(trusted.list().isEmpty());
        try (var left = Files.list(temp.resolve("certificates"))) {
            assertTrue(left.noneMatch(file -> file.toString().endsWith(".pem")), "its file removed too");
        }
    }

    @Test
    void anotherCertificateOnTheSameServerIsRefused() throws Exception {
        Path first = keystore("first", "CN=first", "dns:first.example");
        int port = serve(first, 0);
        String url = "https://127.0.0.1:" + port;
        TrustedCertificates trusted = new TrustedCertificates(temp.resolve("certificates"));
        trusted.trustServer(url, CertificateFacts.sha256(certificate(first)));
        servers.removeFirst().stop(0);
        try {
            serve(keystore("second", "CN=second", "dns:second.example"), port);
        } catch (BindException taken) {
            Assumptions.abort("the port could not be used again at once: " + taken.getMessage());
        }
        assertRefusedForItsCertificate(client(trusted.forModelServers()), url);
    }

    @Test
    void anAuthorityImportedVouchesForTheHostsItsCertificatesName() throws Exception {
        Path local = keystore("local", "CN=localhost", "ip:127.0.0.1,dns:localhost");
        String url = "https://127.0.0.1:" + serve(local, 0);
        Path elsewhere = keystore("elsewhere", "CN=not-this-host", "dns:elsewhere.example");
        String misnamed = "https://127.0.0.1:" + serve(elsewhere, 0);
        TrustedCertificates trusted = new TrustedCertificates(temp.resolve("certificates"));
        HttpClient client = client(trusted.forOnlineServices());
        assertRefusedForItsCertificate(client, url);

        byte[] bundle = (pem(certificate(local)) + pem(certificate(elsewhere))).getBytes(StandardCharsets.US_ASCII);
        assertEquals(List.of("CN=localhost", "CN=not-this-host"), trusted.read("company.pem", bundle).stream().map(CertificateFacts::subject).toList());
        assertTrue(trusted.list().isEmpty(), "reading a file trusts nothing yet");
        trusted.trustAuthorities("company.pem", bundle);

        assertEquals(200, client.send(get(url), HttpResponse.BodyHandlers.ofString()).statusCode());
        assertRefusedForItsCertificate(client, misnamed);
        assertEquals(List.of("company.pem", "company.pem"), new TrustedCertificates(temp.resolve("certificates")).list().stream()
                .map(TrustedCertificates.Trusted::file).toList());

        assertEquals("certificates.noneInFile", assertThrows(JTestsException.class,
                () -> trusted.read("notes.txt", "no certificate".getBytes(StandardCharsets.US_ASCII))).said().key());
        assertEquals("certificates.notHttps", assertThrows(JTestsException.class, () -> trusted.show("http://127.0.0.1:11434")).said().key());
    }

    @Test
    void aServerAddressIsItsHostAndPort() {
        assertEquals("https://llm.example", ServerAddress.of("HTTPS://LLM.example/v1/").origin());
        assertEquals("llm.example:443", ServerAddress.of("https://llm.example").key());
        assertEquals("https://[::1]:8443", ServerAddress.of("https://[::1]:8443").origin());
        assertEquals("::1:8443", ServerAddress.of("https://[::1]:8443").key());
    }

    private static void assertRefusedForItsCertificate(HttpClient client, String url) {
        IOException refused = assertThrows(IOException.class, () -> client.send(get(url), HttpResponse.BodyHandlers.ofString()));
        boolean forItsCertificate = false;
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) forItsCertificate |= cause instanceof CertificateException;
        assertTrue(forItsCertificate, "refused for its certificate: " + refused);
    }

    private static HttpRequest get(String url) {
        return HttpRequest.newBuilder(URI.create(url + "/")).timeout(Duration.ofSeconds(10)).GET().build();
    }

    private static HttpClient client(X509TrustManager trust) {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).sslContext(TrustedCertificates.context(trust)).build();
    }

    /** An https server on this computer showing that keystore's certificate, on that port (0: any). */
    private int serve(Path keystore, int port) throws Exception {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystore)) {
            keys.load(in, PASSWORD.toCharArray());
        }
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, PASSWORD.toCharArray());
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(managers.getKeyManagers(), null, null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            byte[] ok = "ok".getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            exchange.close();
        });
        server.start();
        servers.add(server);
        return server.getAddress().getPort();
    }

    /** A keystore holding a self-signed certificate of that subject and those alternative names, made by keytool. */
    private Path keystore(String name, String subject, String names) throws Exception {
        Path keystore = temp.resolve(name + ".p12");
        boolean windows = System.getProperty("os.name").toLowerCase().contains("windows");
        Path keytool = Path.of(System.getProperty("java.home"), "bin", windows ? "keytool.exe" : "keytool");
        Process made = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "server", "-keyalg", "EC", "-groupname", "secp256r1",
                "-dname", subject, "-ext", "SAN=" + names, "-validity", "30", "-keystore", keystore.toString(), "-storetype", "PKCS12",
                "-storepass", PASSWORD, "-keypass", PASSWORD).redirectErrorStream(true).start();
        String said = new String(made.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(made.waitFor(60, TimeUnit.SECONDS) && made.exitValue() == 0, "keytool: " + said);
        return keystore;
    }

    private static X509Certificate certificate(Path keystore) throws Exception {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystore)) {
            keys.load(in, PASSWORD.toCharArray());
        }
        return (X509Certificate) keys.getCertificate("server");
    }

    private static String pem(X509Certificate certificate) throws Exception {
        return "-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(certificate.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
    }
}
