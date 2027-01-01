package org.jtools.jtests.core.port;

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

/**
 * A language model as JTests asks it: one question, one answer in text. The model module implements it — the integrated model, a local
 * Ollama or OpenAI-compatible server, or Claude — and {@link LanguageModels} chooses which from the user's settings.
 */
public interface LanguageModel {

    /** The model's answer; a {@link ModelException} whose message says, for the user, why there is none. */
    String answer(ModelRequest request) throws ModelException;

    /** Which model this is, for the log: {@code Ollama llama3.2 at http://127.0.0.1:11434}. */
    String describe();

    /** How many characters of a page — its accessibility tree, its DOM — the model is given at most. */
    default int maxPageChars() { return 60_000; }

    /**
     * How many characters a page's accessibility tree and the list of its elements take at most, both together: a step
     * is asked with the two. Room for each in full, unless the model's context or its speed cannot hold that much.
     */
    default int maxTreeAndElementsChars() { return 2 * maxPageChars(); }

    /**
     * Whether the model is a small one, of a few billion parameters: it takes what it is told twice for what is asked,
     * where a larger one makes use of it. False when it is not known.
     */
    default boolean isSmall() { return false; }

    /**
     * Whether a request in French is put in English too, by this model, to find what the site calls in English: "la
     * boulangerie", the page "Bakery status". For a model that takes the first pages and elements it is told; a model
     * that reads them all is not asked for it.
     */
    default boolean isHelpedByEnglish() { return isSmall(); }

    /** Why a model gave no answer: unreachable, refused, too slow, unconfigured. Its message is the user's to read. */
    class ModelException extends Exception {
        public ModelException(String message) { super(message); }

        public ModelException(String message, Throwable cause) { super(message, cause); }
    }

    /** The model's server shows a certificate this computer does not trust: the user may see it and trust it. */
    final class UntrustedCertificate extends ModelException {
        private final String server;

        /** {@code server}: the server's https address, as {@code ServerAddress.origin} writes it. */
        public UntrustedCertificate(String message, String server, Throwable cause) {
            super(message, cause);
            this.server = server;
        }

        public String server() { return server; }
    }
}
