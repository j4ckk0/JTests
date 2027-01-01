package org.jtools.jtests.core.certificate;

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

/** A model's server refused for its certificate, which this computer does not trust: the page offers to see it. */
public final class UntrustedServer extends JTestsException {

    private final String origin;

    public UntrustedServer(String origin) {
        super(Said.of("certificates.untrusted", origin));
        this.origin = origin;
    }

    /** The server, as {@link ServerAddress#origin} writes it. */
    public String origin() { return origin; }
}
