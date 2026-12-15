package org.jtools.jtests.core.build;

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

import java.util.Locale;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * One line of the conversation ({@link ChatLog}): the user's, or JTests' saying what it does, has done, or could not
 * do — a sentence, written in the language of the page that reads it.
 */
public record ChatEntry(Kind kind, Said said) {

    /** The line in English: what the log and the tests read. */
    public String text() {
        return said.english();
    }

    public enum Kind {
        USER,
        /** The user's message sent while JTests works: taken once it has finished. */
        QUEUED,
        INFO, DONE, PROBLEM,
        /** A problem the site's login settles: none was given this session. The page offers to give it there. */
        LOGIN_NEEDED;

        public String jsonName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }

        /** The line a refusal is said on: one the site's login settles ({@link LoginMissingException}), else a problem. */
        public static Kind of(JTestsException refused) {
            return refused instanceof LoginMissingException ? LOGIN_NEEDED : PROBLEM;
        }
    }
}
