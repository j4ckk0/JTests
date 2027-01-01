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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The certificates the user trusts beyond the Java runtime's, kept in {@code ~/.jtests/certificates} — an upgrade
 * replaces the runtime, never this folder. Two kinds:
 * <ul>
 * <li>a <b>server's own</b> certificate, trusted from Language model once the user saw it: that very certificate is
 * then accepted from that host and port only, whatever names it covers and whenever it is valid — a self-signed
 * certificate made for another name, or out of date, the user vouched for. It is never an authority: a self-signed
 * certificate may be one, and would then vouch for any site.</li>
 * <li>an <b>authority</b>, imported from a file (a company's own, a proxy's): it signs servers' certificates, which are
 * then checked as usual — the host's name included.</li>
 * </ul>
 * The trust managers read what is trusted at each handshake; a connection already open has had its handshake, so
 * whoever holds one is told of each change ({@link #onChange}) to open new ones.
 */
public final class TrustedCertificates {

    /**
     * A certificate trusted: for a server's own, its {@code server} ({@link ServerAddress#origin}); for an authority, the
     * {@code file} it was imported from.
     */
    public record Trusted(String server, String file, CertificateFacts facts) {}

    /** What a server shows: its address, and its certificates, its own first. */
    public record Shown(String origin, List<CertificateFacts> chain) {}

    /** The largest certificate file read: a certificate weighs a few kilobytes, an authorities' bundle a few hundred. */
    public static final int MOST_BYTES = 1_000_000;
    /** What is trusted, by kind: {@code server.host:port=fingerprint}, {@code authority.fingerprint=file}. */
    static final String INDEX = "trusted.properties";
    private static final String SERVER = "server.";
    private static final String AUTHORITY = "authority.";
    private static final String PEM_BEGIN = "-----BEGIN CERTIFICATE-----\n";
    private static final String PEM_END = "\n-----END CERTIFICATE-----\n";
    private static final Logger LOG = Logger.getLogger(TrustedCertificates.class.getName());

    /** What is trusted now, and the authorities' trust manager made from it. */
    private record State(Map<String, String> servers, Map<String, String> authorities, Map<String, X509Certificate> certificates,
            X509ExtendedTrustManager checked) {

        /** Whether that server's certificate is the one the user trusted from it. */
        boolean trusts(String host, int port, X509Certificate[] chain) {
            if (host == null || chain == null || chain.length == 0) return false;
            String fingerprint = servers.get(new ServerAddress(host, port).key());
            return fingerprint != null && fingerprint.equals(CertificateFacts.sha256(chain[0]));
        }
    }

    private final Path folder;
    private final List<Runnable> changes = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile State state;

    /** The certificates kept in that folder; a file damaged or gone is left out, and said in the log. */
    public TrustedCertificates(Path folder) {
        this.folder = folder;
        this.state = load();
    }

    /**
     * The trust of a model's server — Ollama, an OpenAI-compatible one: the Java runtime's authorities, the ones
     * imported, the servers' own certificates trusted.
     */
    public X509ExtendedTrustManager forModelServers() { return new Checking(true); }

    /**
     * The trust of an online service — Anthropic: the Java runtime's authorities and the ones imported, never a
     * server's own certificate.
     */
    public X509ExtendedTrustManager forOnlineServices() { return new Checking(false); }

    /** Runs {@code then} after each change of what is trusted: connections open before it were checked before it. */
    public void onChange(Runnable then) {
        changes.add(then);
    }

    /** A TLS context trusting what {@code trust} trusts. */
    public static SSLContext context(X509TrustManager trust) {
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {trust}, null);
            return context;
        } catch (GeneralSecurityException noTls) {
            throw new IllegalStateException("this Java runtime has no TLS", noTls);
        }
    }

    /** The certificates trusted: the servers' own by address, then the authorities by subject. */
    public List<Trusted> list() {
        State now = state;
        List<Trusted> trusted = new ArrayList<>();
        now.servers.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(server -> {
            X509Certificate certificate = now.certificates.get(server.getValue());
            if (certificate != null) trusted.add(new Trusted(address(server.getKey()).origin(), "", CertificateFacts.of(certificate)));
        });
        now.authorities.entrySet().stream()
                .map(authority -> now.certificates.containsKey(authority.getKey())
                        ? new Trusted("", authority.getValue(), CertificateFacts.of(now.certificates.get(authority.getKey()))) : null)
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing((Trusted authority) -> authority.facts().subject()))
                .forEach(trusted::add);
        return List.copyOf(trusted);
    }

    /** The certificates the server at that https address shows, read without sending it anything. */
    public Shown show(String url) {
        ServerAddress server = ServerAddress.of(url);
        return new Shown(server.origin(), ServerProbe.chain(server).stream().map(CertificateFacts::of).toList());
    }

    /**
     * Trusts the certificate the server at that address shows, the one the user saw: its {@code fingerprint}. The
     * server is asked again; a certificate other than the one seen is refused. It replaces one trusted before from there.
     */
    public synchronized void trustServer(String url, String fingerprint) {
        ServerAddress server = ServerAddress.of(url);
        X509Certificate shown = ServerProbe.chain(server).getFirst();
        if (!CertificateFacts.sha256(shown).equals(CertificateFacts.normalized(fingerprint))) {
            throw new JTestsException(Said.of("certificates.changed", server.origin()));
        }
        State now = state;
        Map<String, String> servers = new LinkedHashMap<>(now.servers);
        servers.put(server.key(), CertificateFacts.sha256(shown));
        Map<String, X509Certificate> certificates = new LinkedHashMap<>(now.certificates);
        certificates.put(CertificateFacts.sha256(shown), shown);
        save(servers, now.authorities, certificates);
        LOG.info(() -> "certificate trusted for " + server.origin() + ": " + CertificateFacts.sha256(shown));
    }

    /** The certificates a file holds — PEM or DER, one or a bundle —, for the user to see before trusting them. */
    public List<CertificateFacts> read(String file, byte[] content) {
        return parse(file, content).stream().map(CertificateFacts::of).toList();
    }

    /** Trusts the certificates of that file as authorities: the servers' certificates they sign are trusted. */
    public synchronized void trustAuthorities(String file, byte[] content) {
        List<X509Certificate> read = parse(file, content);
        State now = state;
        Map<String, String> authorities = new LinkedHashMap<>(now.authorities);
        Map<String, X509Certificate> certificates = new LinkedHashMap<>(now.certificates);
        for (X509Certificate authority : read) {
            authorities.put(CertificateFacts.sha256(authority), file);
            certificates.put(CertificateFacts.sha256(authority), authority);
        }
        save(now.servers, authorities, certificates);
        LOG.info(() -> read.size() + " authorities trusted from " + file);
    }

    /** No longer trusts the certificate of that fingerprint, as a server's or an authority. */
    public synchronized void remove(String fingerprint) {
        String sha256 = CertificateFacts.normalized(fingerprint);
        State now = state;
        if (!now.certificates.containsKey(sha256)) throw new JTestsException(Said.of("certificates.unknown", fingerprint));
        Map<String, String> servers = new LinkedHashMap<>(now.servers);
        servers.values().removeIf(sha256::equals);
        Map<String, String> authorities = new LinkedHashMap<>(now.authorities);
        authorities.remove(sha256);
        Map<String, X509Certificate> certificates = new LinkedHashMap<>(now.certificates);
        certificates.remove(sha256);
        save(servers, authorities, certificates);
        LOG.info(() -> "certificate no longer trusted: " + sha256);
    }

    private static List<X509Certificate> parse(String file, byte[] content) {
        if (content.length > MOST_BYTES) throw new JTestsException(Said.of("certificates.tooLarge", file));
        List<X509Certificate> read = new ArrayList<>();
        try {
            for (Certificate certificate : CertificateFactory.getInstance("X.509").generateCertificates(new ByteArrayInputStream(content))) {
                if (certificate instanceof X509Certificate x509) read.add(x509);
            }
        } catch (CertificateException | RuntimeException unreadable) {
            throw new JTestsException(Said.of("certificates.noneInFile", file));
        }
        if (read.isEmpty()) throw new JTestsException(Said.of("certificates.noneInFile", file));
        return read;
    }

    /** Keeps what is trusted — the certificates first, then the index naming them — and trusts it from now on. */
    private void save(Map<String, String> servers, Map<String, String> authorities, Map<String, X509Certificate> certificates) {
        try {
            Files.createDirectories(folder);
            for (Map.Entry<String, X509Certificate> certificate : certificates.entrySet()) {
                Path pem = folder.resolve(fileOf(certificate.getKey()));
                if (!Files.exists(pem)) write(pem, pem(certificate.getValue()).getBytes(StandardCharsets.US_ASCII));
            }
            Properties index = new Properties();
            servers.forEach((server, sha256) -> index.setProperty(SERVER + server, sha256));
            authorities.forEach((sha256, file) -> index.setProperty(AUTHORITY + sha256, file));
            Path part = folder.resolve(INDEX + ".part");
            try (OutputStream out = Files.newOutputStream(part)) {
                index.store(out, "JTests: the certificates trusted beyond the Java runtime's (Language model)");
            }
            Files.move(part, folder.resolve(INDEX), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            try (var kept = Files.list(folder)) {
                for (Path file : kept.toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".pem") && certificates.keySet().stream().map(TrustedCertificates::fileOf).noneMatch(name::equals)) Files.deleteIfExists(file);
                }
            }
        } catch (IOException failed) {
            throw new JTestsException(Said.of("certificates.unwritable", folder.toString(), Said.asIs(String.valueOf(failed.getMessage()))));
        }
        state = new State(Map.copyOf(servers), Map.copyOf(authorities), Map.copyOf(certificates), checked(authoritiesOf(authorities, certificates)));
        changes.forEach(Runnable::run);
    }

    private State load() {
        Map<String, String> servers = new LinkedHashMap<>();
        Map<String, String> authorities = new LinkedHashMap<>();
        Map<String, X509Certificate> certificates = new LinkedHashMap<>();
        Path indexFile = folder.resolve(INDEX);
        if (Files.isRegularFile(indexFile)) {
            Properties index = new Properties();
            try (Reader in = Files.newBufferedReader(indexFile, StandardCharsets.ISO_8859_1)) {
                index.load(in);
            } catch (IOException | IllegalArgumentException unreadable) {
                LOG.warning(() -> "the certificates trusted could not be read from " + indexFile + ": " + unreadable.getMessage());
            }
            for (String key : index.stringPropertyNames()) {
                String value = index.getProperty(key);
                String sha256 = key.startsWith(SERVER) ? value : key.startsWith(AUTHORITY) ? key.substring(AUTHORITY.length()) : null;
                if (sha256 == null) continue;
                X509Certificate certificate = certificates.containsKey(sha256) ? certificates.get(sha256) : readKept(sha256);
                if (certificate == null) continue;
                certificates.put(sha256, certificate);
                if (key.startsWith(SERVER)) servers.put(key.substring(SERVER.length()), sha256);
                else authorities.put(sha256, value);
            }
        }
        return new State(Map.copyOf(servers), Map.copyOf(authorities), Map.copyOf(certificates), checked(authoritiesOf(authorities, certificates)));
    }

    /** A certificate kept, if its file is there and is the certificate its name says. */
    private X509Certificate readKept(String sha256) {
        Path pem = folder.resolve(fileOf(sha256));
        try (InputStream in = Files.newInputStream(pem)) {
            X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
            if (CertificateFacts.sha256(certificate).equals(sha256)) return certificate;
            LOG.warning(() -> pem + " is not the certificate it is named after: left out");
        } catch (IOException | CertificateException | ClassCastException unreadable) {
            LOG.warning(() -> "a certificate trusted could not be read from " + pem + ": " + unreadable.getMessage());
        }
        return null;
    }

    private static List<X509Certificate> authoritiesOf(Map<String, String> authorities, Map<String, X509Certificate> certificates) {
        return authorities.keySet().stream().map(certificates::get).filter(java.util.Objects::nonNull).toList();
    }

    /** The Java runtime's trust, with the authorities imported beside its own: chains and host names checked as usual. */
    private static X509ExtendedTrustManager checked(List<X509Certificate> authorities) {
        try {
            X509ExtendedTrustManager runtime = trustOf(null);
            if (authorities.isEmpty()) return runtime;
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            int alias = 0;
            for (X509Certificate certificate : runtime.getAcceptedIssuers()) store.setCertificateEntry("runtime-" + alias++, certificate);
            for (X509Certificate certificate : authorities) store.setCertificateEntry("imported-" + alias++, certificate);
            return trustOf(store);
        } catch (GeneralSecurityException | IOException noTrust) {
            throw new IllegalStateException("the Java runtime's trust could not be read", noTrust);
        }
    }

    private static X509ExtendedTrustManager trustOf(KeyStore store) throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(store);
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509ExtendedTrustManager extended) return extended;
        }
        throw new IllegalStateException("the Java runtime has no X.509 trust manager");
    }

    private static ServerAddress address(String key) {
        int colon = key.lastIndexOf(':');
        return new ServerAddress(key.substring(0, colon), Integer.parseInt(key.substring(colon + 1)));
    }

    private static String fileOf(String sha256) {
        return sha256.replace(":", "").toLowerCase(java.util.Locale.ROOT) + ".pem";
    }

    private static String pem(X509Certificate certificate) {
        try {
            return PEM_BEGIN + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(certificate.getEncoded()) + PEM_END;
        } catch (java.security.cert.CertificateEncodingException impossible) {
            throw new IllegalStateException("a certificate JTests read cannot be written", impossible);
        }
    }

    private static void write(Path file, byte[] content) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.write(part, content);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * Checks a server's certificates against what is trusted at the handshake: a server's own certificate trusted from
     * there accepted as it is ({@code servers}), else the authorities' usual check, the host's name included.
     */
    private final class Checking extends X509ExtendedTrustManager {

        private final boolean servers;

        Checking(boolean servers) {
            this.servers = servers;
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            State now = state;
            if (servers && engine != null && now.trusts(engine.getPeerHost(), engine.getPeerPort(), chain)) return;
            now.checked.checkServerTrusted(chain, authType, engine);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            State now = state;
            SSLSession handshake = socket instanceof SSLSocket tls ? tls.getHandshakeSession() : null;
            if (servers && handshake != null && now.trusts(handshake.getPeerHost(), handshake.getPeerPort(), chain)) return;
            now.checked.checkServerTrusted(chain, authType, socket);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            // no host known: only the authorities can vouch
            state.checked.checkServerTrusted(chain, authType);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
            state.checked.checkClientTrusted(chain, authType, engine);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            state.checked.checkClientTrusted(chain, authType, socket);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            state.checked.checkClientTrusted(chain, authType);
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() { return state.checked.getAcceptedIssuers(); }
    }
}
