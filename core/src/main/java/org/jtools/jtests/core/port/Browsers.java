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

import org.jtools.jtests.core.port.Browser.BrowserException;

/**
 * Opens a new browser: the browser module's, given to {@code JTests} by the program. {@code visible} asks for a
 * window the user sees (a demo, a login by hand, "Let me show you"); otherwise none, the browser working out of
 * sight. The program may open none even when one is asked for (its {@code --headless}).
 */
@FunctionalInterface
public interface Browsers {
    Browser launch(boolean visible) throws BrowserException;

    /**
     * A browser out of sight for the site map, and for the tests made from it: one where a site's service workers never
     * run, so that nothing a page sends escapes {@link Browser#onlyRead}. Build's browser keeps them.
     */
    default Browser launchToMap() throws BrowserException {
        return launch(false);
    }
}
