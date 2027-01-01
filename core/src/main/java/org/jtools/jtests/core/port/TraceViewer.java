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

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;

/**
 * Playwright's Trace Viewer, the browser module's: a run's trace shown on an origin of its own, never JTests' page's —
 * the trace holds the site's pages, their scripts included, which the viewer renders.
 */
public interface TraceViewer extends AutoCloseable {

    /** The viewer where none was given (the tests' workbenches): it shows no trace, and says so. */
    TraceViewer NONE = trace -> {
        throw new Missing();
    };

    /** This program carries no viewer: JTests says so in the page's language. */
    final class Missing extends IOException {
        public Missing() { super("No trace viewer in this program."); }
    }

    /** The address where the viewer shows that trace, from this computer only. */
    URI show(Path trace) throws IOException;

    /** The program's end: the viewer stops serving. */
    @Override
    default void close() {}
}
