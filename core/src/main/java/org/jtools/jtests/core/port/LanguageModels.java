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

import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.certificate.TrustedCertificates;


/** Makes the language model the user's settings name: the model module's, given to {@code JTests} by the program. */
@FunctionalInterface
public interface LanguageModels {

    /** The model of complete settings ({@link ModelSettings#isComplete()}) of a provider other than the integrated one. */
    LanguageModel of(ModelSettings settings);

    /**
     * The integrated model: llama.cpp's server, at that path, running that GGUF model on this computer. One at a time:
     * asking for another stops the one running. A program that runs none refuses.
     */
    default LanguageModel integrated(Path server, IntegratedModel model) {
        throw new IllegalStateException("this program runs no integrated model");
    }

    /** The certificates the user trusts, for the connections to the models made from now on; none given, the Java runtime's alone. */
    default void trust(TrustedCertificates certificates) {}

    /** Stops the integrated model's server, when it runs: before its files are replaced or removed, or another provider chosen. */
    default void stopIntegrated() {}

    /**
     * The model asked last is no longer used: one that JTests had loaded in the memory of this computer leaves it. Never
     * waited for, and never fails.
     */
    default void letGo() {}

    /**
     * The models the provider of these settings serves, by the names to choose from, sorted: asked of the server, or of
     * Anthropic with the key. None for a provider that has nothing to choose (none, the integrated one).
     */
    default List<String> available(ModelSettings settings) throws LanguageModel.ModelException { return List.of(); }
}
