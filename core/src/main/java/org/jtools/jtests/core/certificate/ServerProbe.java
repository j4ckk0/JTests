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

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The certificates a server shows, read by a TLS handshake alone, for the user to see before trusting one: nothing is
 * sent on that connection — no request, no API key —, and it is closed once the handshake is done.
 */
final class ServerProbe {

    /** How long the server is waited for: it answers a handshake at once, or not at all. */
    private static final int TIMEOUT_MILLIS = 10_000;

    private ServerProbe() {}

    /** The certificates the server shows, its own first. */
    static List<X509Certificate> chain(ServerAddress server) {
        Recorder recorder = new Recorder();
        SSLContext context;
        try {
            context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {recorder}, null);
        } catch (GeneralSecurityException noTls) {
            throw new IllegalStateException("this Java runtime has no TLS", noTls);
        }
        try (Socket plain = new Socket()) {
            plain.connect(new InetSocketAddress(server.host(), server.port()), TIMEOUT_MILLIS);
            plain.setSoTimeout(TIMEOUT_MILLIS);
            try (SSLSocket tls = (SSLSocket) context.getSocketFactory().createSocket(plain, server.host(), server.port(), true)) {
                tls.startHandshake();
            }
        } catch (IOException failed) {
            // a server that asks for a client's certificate ends the handshake after showing its own: that is enough
            if (recorder.chain.isEmpty()) {
                throw new JTestsException(Said.of("certificates.unreachable", server.origin(), Said.asIs(String.valueOf(failed.getMessage()))));
            }
        }
        if (recorder.chain.isEmpty()) throw new JTestsException(Said.of("certificates.unreachable", server.origin(), Said.NOTHING));
        return recorder.chain;
    }

    /** Keeps the certificates the server shows and lets the handshake end: only to read them, never to send anything. */
    private static final class Recorder extends X509ExtendedTrustManager {

        private volatile List<X509Certificate> chain = List.of();

        @Override
        public void checkServerTrusted(X509Certificate[] shown, String authType) { chain = List.of(shown); }

        @Override
        public void checkServerTrusted(X509Certificate[] shown, String authType, Socket socket) { chain = List.of(shown); }

        @Override
        public void checkServerTrusted(X509Certificate[] shown, String authType, SSLEngine engine) { chain = List.of(shown); }

        @Override
        public void checkClientTrusted(X509Certificate[] shown, String authType) throws CertificateException { throw notAServer(); }

        @Override
        public void checkClientTrusted(X509Certificate[] shown, String authType, Socket socket) throws CertificateException { throw notAServer(); }

        @Override
        public void checkClientTrusted(X509Certificate[] shown, String authType, SSLEngine engine) throws CertificateException { throw notAServer(); }

        @Override
        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }

        private static CertificateException notAServer() {
            return new CertificateException("JTests reads a server's certificate, never a client's");
        }
    }
}
