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

/**
 * Why JTests cannot do what the user asked now — not connected, no model chosen, a model that gave no usable step, a
 * name already taken, a test that does not compile, a browser that failed. Its message is the user's to read, and
 * never holds their credentials.
 */
public class JTestsException extends RuntimeException {

    /** What it says, in whichever language it is read: null for one whose message JTests has not translated yet. */
    private final Said said;

    public JTestsException(String message) {
        super(message);
        this.said = null;
    }

    /** One whose message is a sentence, said in the language of the page that reads it; its message is the English. */
    public JTestsException(Said said) {
        super(said.english());
        this.said = said;
    }

    /** What it says: its sentence, or its message as it is. */
    public Said said() {
        return said != null ? said : Said.asIs(getMessage());
    }
}
