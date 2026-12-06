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

import java.util.Objects;

/**
 * What JTests asks a language model: its instructions, the question, and — for a screenshot's analysis — the page
 * as a PNG image, which only a model that reads images can answer.
 */
public record ModelRequest(String system, String question, byte[] screenshotPng) {

    public ModelRequest {
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(question, "question");
    }

    public static ModelRequest text(String system, String question) { return new ModelRequest(system, question, null); }

    public boolean hasScreenshot() { return screenshotPng != null && screenshotPng.length > 0; }
}
