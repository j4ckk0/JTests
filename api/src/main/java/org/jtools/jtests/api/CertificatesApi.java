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

import static org.jtools.jtests.api.ApiBodies.text;

import java.util.List;
import java.util.Map;

import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.certificate.CertificateFacts;
import org.jtools.jtests.core.certificate.TrustedCertificates;

/**
 * The certificates trusted beyond the Java runtime's, for Language model: those trusted, a server's seen before it is
 * trusted, a file's read before its authorities are. A file is sent as it is (a DER file is no text); a server's
 * certificate is trusted by the fingerprint the page showed, the server asked again. The changes answer the list.
 */
final class CertificatesApi {

    static final String CERTIFICATES = WebServer.API + "/certificates";
    /** {"url"}: the certificates the server at that https address shows. */
    static final String SERVER = CERTIFICATES + "/server";
    /** {"url", "sha256"}: trusts that server's certificate, the one the page showed. */
    static final String TRUST = CERTIFICATES + "/trust";
    /** A file's bytes, its name as {@code ?file=}: the certificates it holds. */
    static final String READ = CERTIFICATES + "/read";
    /** A file's bytes, its name as {@code ?file=}: trusts the certificates it holds as authorities. */
    static final String IMPORT = CERTIFICATES + "/import";
    /** {"sha256"}: no longer trusts that certificate. */
    static final String REMOVE = CERTIFICATES + "/remove";

    private CertificatesApi() {}

    static void endpoints(WebServer server, JTests application) {
        TrustedCertificates certificates = application.certificates();
        SaidRoutes.on(server)
                .get(CERTIFICATES, ex -> list(certificates))
                .post(SERVER, ex -> {
                    TrustedCertificates.Shown shown = certificates.show(text(ex.jsonObject(), "url"));
                    Map<String, Object> out = Json.obj();
                    out.put("origin", shown.origin());
                    out.put("chain", shown.chain().stream().map(CertificatesApi::facts).toList());
                    return out;
                })
                .post(TRUST, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    certificates.trustServer(text(body, "url"), text(body, "sha256"));
                    return list(certificates);
                })
                .post(READ, ex -> Map.of("certificates", certificates.read(ex.query("file", ""), file(ex)).stream().map(CertificatesApi::facts).toList()))
                .post(IMPORT, ex -> {
                    certificates.trustAuthorities(ex.query("file", ""), file(ex));
                    return list(certificates);
                })
                .post(REMOVE, ex -> {
                    certificates.remove(text(ex.jsonObject(), "sha256"));
                    return list(certificates);
                });
    }

    /** The file sent, read no further than the largest JTests reads: the request says nothing it must be believed on. */
    private static byte[] file(org.jtools.framework.server.Exchange ex) throws java.io.IOException {
        return ex.getRequestBody().readNBytes(TrustedCertificates.MOST_BYTES + 1);
    }

    private static Map<String, Object> list(TrustedCertificates certificates) {
        List<Map<String, Object>> trusted = certificates.list().stream().map(one -> {
            Map<String, Object> out = facts(one.facts());
            out.put("server", one.server());
            out.put("file", one.file());
            return out;
        }).toList();
        return Map.of("certificates", trusted);
    }

    static Map<String, Object> facts(CertificateFacts facts) {
        Map<String, Object> out = Json.obj();
        out.put("subject", facts.subject());
        out.put("issuer", facts.issuer());
        out.put("validFrom", facts.validFrom());
        out.put("validUntil", facts.validUntil());
        out.put("expired", facts.expired());
        out.put("selfSigned", facts.selfSigned());
        out.put("names", facts.names());
        out.put("sha256", facts.sha256());
        return out;
    }
}
