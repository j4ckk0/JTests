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

/**
 * A web site under test: its id (a folder of the workspace), the name the user gave it, its address, and whether the
 * user lets a test's variants send its forms — a variant types what the test does not, and the site may keep it:
 * asked once, kept with the site.
 */
public record Site(String id, String name, String url, boolean variantsMaySend) {

    /** A site whose variants have not been allowed to send its forms. */
    public Site(String id, String name, String url) {
        this(id, name, url, false);
    }

    /** This site, its variants allowed to send its forms, or not. */
    public Site withVariantsMaySend(boolean allowed) {
        return new Site(id, name, url, allowed);
    }
}
