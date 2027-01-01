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

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;

/**
 * What the user reads of a certificate before trusting it: whom it was made for (its subject and the names it covers),
 * who signed it, when it is valid, whether it signed itself, and its SHA-256 fingerprint — what its owner can confirm.
 */
public record CertificateFacts(String subject, String issuer, String validFrom, String validUntil, boolean expired, boolean selfSigned,
        List<String> names, String sha256) {

    /** A subject alternative name's types: a host name, an IP address. */
    private static final int DNS_NAME = 2, IP_ADDRESS = 7;

    static CertificateFacts of(X509Certificate certificate) {
        Instant now = Instant.now();
        return new CertificateFacts(certificate.getSubjectX500Principal().getName(), certificate.getIssuerX500Principal().getName(),
                day(certificate.getNotBefore().toInstant()), day(certificate.getNotAfter().toInstant()),
                now.isAfter(certificate.getNotAfter().toInstant()) || now.isBefore(certificate.getNotBefore().toInstant()),
                selfSigned(certificate), names(certificate), sha256(certificate));
    }

    /** The certificate's SHA-256 fingerprint, as browsers and {@code keytool} show it: hexadecimal pairs and colons. */
    public static String sha256(X509Certificate certificate) {
        try {
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (NoSuchAlgorithmException | java.security.cert.CertificateEncodingException impossible) {
            throw new IllegalStateException("a certificate JTests read has no SHA-256", impossible);
        }
    }

    /** A fingerprint as the user may paste it — lower case, spaces, no colons —, written as {@link #sha256} writes it. */
    static String normalized(String fingerprint) {
        String hex = fingerprint.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(java.util.Locale.ROOT);
        return hex.length() == 64 ? HexFormat.ofDelimiter(":").withUpperCase().formatHex(HexFormat.of().parseHex(hex)) : fingerprint.strip();
    }

    private static String day(Instant instant) {
        return instant.atZone(ZoneOffset.UTC).toLocalDate().toString();
    }

    private static boolean selfSigned(X509Certificate certificate) {
        if (!certificate.getSubjectX500Principal().equals(certificate.getIssuerX500Principal())) return false;
        try {
            certificate.verify(certificate.getPublicKey());
            return true;
        } catch (java.security.GeneralSecurityException signedByAnother) {
            return false;
        }
    }

    private static List<String> names(X509Certificate certificate) {
        List<String> names = new ArrayList<>();
        try {
            Collection<List<?>> alternatives = certificate.getSubjectAlternativeNames();
            if (alternatives == null) return List.of();
            for (List<?> name : alternatives) {
                if (name.size() == 2 && name.get(0) instanceof Integer type && (type == DNS_NAME || type == IP_ADDRESS)) names.add(String.valueOf(name.get(1)));
            }
        } catch (CertificateParsingException unreadable) {
            return List.of();
        }
        return List.copyOf(names);
    }
}
