package org.jtools.jtests.core.workbench;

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

/** How a run is, or how it ended. */
public enum RunStatus {
    RUNNING, PASSED, FAILED, CANCELLED,
    /** A test did not run — skipped, or aborted —, and none failed: not passed. */
    SKIPPED,
    /** It could not run: a test that does not compile, a browser that is not installed. */
    ERROR;

    public String jsonName() { return name().toLowerCase(Locale.ROOT); }

    /** A status as {@link #jsonName()} wrote it; a name it does not know reads as an error. */
    public static RunStatus fromJsonName(String name) {
        for (RunStatus status : values()) if (status.jsonName().equals(name)) return status;
        return ERROR;
    }
}
