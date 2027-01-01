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

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * Why JTests cannot go on: the site's login is needed — the test logs in, or the page asks for a login — and none was
 * given this session. Its message says where to give it, and the page offers to give it there: said in the chat, its
 * line is {@link ChatEntry.Kind#LOGIN_NEEDED}; refusing a call, its answer says {@code needsLogin}. When the
 * builder stops on it, the {@link Conversation} keeps the message it was working on, and says it again once the login
 * is given.
 */
public final class LoginMissingException extends JTestsException {

    LoginMissingException(String message) {
        super(message);
    }

    LoginMissingException(Said said) {
        super(said);
    }
}
