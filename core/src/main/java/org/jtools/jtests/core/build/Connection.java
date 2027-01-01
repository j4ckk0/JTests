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

/** Where Build's browser is, as {@link SiteConnection} keeps it: the page shows it, and the session acts on it. */
public enum Connection {
    DISCONNECTED, LOGGED_IN,
    /** The login form was not found or not left: the user logs in by hand in a browser window, then says so. */
    LOGIN_BY_HAND;

    public String jsonName() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }
}
