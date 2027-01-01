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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jtools.jtests.core.Said;


/**
 * The conversation about the test worked on: what the user said, and what JTests did, as it did it. In memory only,
 * begun again with each test; its lines are scrubbed of the credentials before they are written here.
 */
final class ChatLog {

    /** The most lines kept: the oldest go first. */
    static final int MAX_LINES = 300;

    private final List<ChatEntry> entries = new CopyOnWriteArrayList<>();

    void add(ChatEntry.Kind kind, Said said) {
        add(new ChatEntry(kind, said));
    }

    void add(ChatEntry entry) {
        entries.add(entry);
        while (entries.size() > MAX_LINES) entries.removeFirst();
    }

    List<ChatEntry> entries() { return List.copyOf(entries); }

    void clear() { entries.clear(); }
}
