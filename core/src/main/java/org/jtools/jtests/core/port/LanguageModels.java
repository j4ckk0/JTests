package org.jtools.jtests.core.port;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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

import java.util.List;

/** Makes the language model the user's settings name: the model module's, given to {@code JTests} by the program. */
@FunctionalInterface
public interface LanguageModels {

    /** The model of complete settings ({@link ModelSettings#isComplete()}). */
    LanguageModel of(ModelSettings settings);

    /** Whether this program can give a model of that provider: the integrated one only in a "with model" distribution. */
    default boolean offers(ModelSettings.Provider provider) { return provider != ModelSettings.Provider.EMBEDDED; }

    /**
     * The models the provider of these settings serves, by the names to choose from, sorted: asked of the server, or of
     * Anthropic with the key. None for a provider that has nothing to choose (none, the integrated one).
     */
    default List<String> available(ModelSettings settings) throws LanguageModel.ModelException { return List.of(); }
}
