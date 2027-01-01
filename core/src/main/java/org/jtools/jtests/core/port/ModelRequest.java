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

import java.util.Objects;

/**
 * What JTests asks a language model: its instructions, the question, — for a screenshot's analysis — the page as a
 * PNG image, which only a model that reads images can answer, and the most tokens its answer may take. That cap stops
 * a small model that writes on without end: such an answer is refused long before the time allowed runs out,
 * instead of holding the chat until then. It is set far above the longest answer a prompt asks for.
 */
public record ModelRequest(String system, String question, byte[] screenshotPng, int answerTokens) {

    /** An answer of a few paragraphs: what a request that says no other cap may take. */
    public static final int FEW_PARAGRAPHS = 2_048;

    public ModelRequest {
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(question, "question");
        if (answerTokens <= 0) throw new IllegalArgumentException("answerTokens: " + answerTokens);
    }

    public ModelRequest(String system, String question, byte[] screenshotPng) {
        this(system, question, screenshotPng, FEW_PARAGRAPHS);
    }

    public static ModelRequest text(String system, String question) { return text(system, question, FEW_PARAGRAPHS); }

    public static ModelRequest text(String system, String question, int answerTokens) {
        return new ModelRequest(system, question, null, answerTokens);
    }

    public boolean hasScreenshot() { return screenshotPng != null && screenshotPng.length > 0; }
}
