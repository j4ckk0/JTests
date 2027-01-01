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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jtools.jtests.core.port.ModelSettings.Provider;
import org.junit.jupiter.api.Test;

class ModelSettingsTest {

    @Test
    void saysWhetherWhatTheModelIsSentLeavesThisComputer() {
        assertFalse(new ModelSettings(Provider.NONE, "", "", "").leavesThisComputer());
        assertFalse(ModelSettings.embedded().leavesThisComputer());
        assertFalse(new ModelSettings(Provider.OLLAMA, "http://127.0.0.1:11434", "qwen3:1.7b", "").leavesThisComputer());
        assertFalse(new ModelSettings(Provider.OPENAI_COMPATIBLE, "http://localhost:8080/v1", "m", "").leavesThisComputer());
        assertTrue(new ModelSettings(Provider.OLLAMA, "http://gpu.example:11434", "qwen3:1.7b", "").leavesThisComputer(), "another computer");
        assertTrue(new ModelSettings(Provider.OPENAI_COMPATIBLE, "http://127.example.com/v1", "m", "").leavesThisComputer(), "a name, not a loopback address");
        assertTrue(new ModelSettings(Provider.OLLAMA, "not an address", "m", "").leavesThisComputer(), "an address that cannot be read");
        assertTrue(new ModelSettings(Provider.CLAUDE, "", "claude-opus-5-5", "").leavesThisComputer());
    }
}
