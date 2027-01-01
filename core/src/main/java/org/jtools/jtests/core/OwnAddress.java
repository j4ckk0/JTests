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

import java.net.URI;
import java.util.Locale;
import java.util.function.IntSupplier;

/**
 * This program's own address, and the rule it keeps: JTests never builds, shows, runs nor maps its own page. A test
 * acting on it would act on this very program — its page under test clicking in Build, which builds it. A site is
 * JTests itself when it is on this computer, at the port the page is served on.
 */
public final class OwnAddress {

    /** The port the page is served on, read when asked; 0, never an address's port, until a server says it. */
    private volatile IntSupplier port = () -> 0;

    /**
     * The port the page is served on, asked of its server each time: given once, when the API is mounted on it. The
     * server listens before any request comes, and tells the port it took — the one the command line, the Settings
     * menu or jtests.ini named, or a free one for port 0.
     */
    public void servedOn(IntSupplier port) {
        this.port = port;
    }

    /** Whether that address is this program's own page: on this computer, at the port it serves. */
    public boolean isItself(String address) {
        int own = port.getAsInt();
        if (own == 0) return false;
        try {
            URI url = WebAddress.parse(address);
            String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
            // 0.0.0.0 reaches this computer too, as a site's address
            boolean here = ThisComputer.isHost(host) || host.equals("0.0.0.0");
            int addressPort = url.getPort() != -1 ? url.getPort() : "https".equals(url.getScheme()) ? 443 : 80;
            return here && addressPort == own;
        } catch (JTestsException notAnAddress) {
            return false;
        }
    }

    /** Refuses to act on JTests itself, saying how to test JTests: another one, on another port. */
    public void refuseItself(String address) {
        if (isItself(address)) {
            throw new JTestsException(address + " is this JTests itself: a test built, shown or run on it acts on this very page. "
                    + "To test JTests, start another one on another port (scripts/linux/run.sh --port 8097) and add that one.");
        }
    }
}
