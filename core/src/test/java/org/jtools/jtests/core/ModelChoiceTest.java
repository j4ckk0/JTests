package org.jtools.jtests.core;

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

import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettings.Provider;
import org.junit.jupiter.api.Test;

class ModelChoiceTest {

    @Test
    void listsAProvidersModelsUnaskedOnlyFromAServerOnThisComputer() {
        assertTrue(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OLLAMA, "http://127.0.0.1:11434", "", "")));
        assertTrue(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OPENAI_COMPATIBLE, "http://localhost:8080/v1", "", "key")));
        assertTrue(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OLLAMA, "http://[::1]:11434", "", "")));
        assertFalse(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OPENAI_COMPATIBLE, "https://models.example/v1", "", "key")),
                "the key leaves this computer on a click only");
        assertFalse(ModelChoice.mayAskUnasked(new ModelSettings(Provider.CLAUDE, "", "", "sk-ant-key")));
        assertFalse(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OLLAMA, "", "", "")), "no address yet");
        assertFalse(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OLLAMA, "not an address at all", "", "")));
        assertFalse(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OPENAI_COMPATIBLE, "http://127.example.com:11434", "", "key")),
                "a name that starts like a loopback address is another computer's");
        assertTrue(ModelChoice.mayAskUnasked(new ModelSettings(Provider.OLLAMA, "http://127.1.2.3:11434", "", "")));
    }
}
