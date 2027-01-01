package org.jtools.jtests.core.build;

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

import java.util.Locale;

/**
 * What a message of the chat is for, as the user chose it beside the message box: the test built — steps added, or
 * its steps changed —, or a question answered about the site or about JTests, which changes nothing.
 */
public enum ChatMode {
    BUILD, ASK;

    public String jsonName() { return name().toLowerCase(Locale.ROOT); }

    /** The mode a JSON name names: {@code build} (the default, when it names none) or {@code ask}. */
    public static ChatMode fromJsonName(String name) {
        return switch (name == null ? "" : name) {
            case "", "build" -> BUILD;
            case "ask" -> ASK;
            default -> throw new IllegalArgumentException("mode: build or ask");
        };
    }
}
