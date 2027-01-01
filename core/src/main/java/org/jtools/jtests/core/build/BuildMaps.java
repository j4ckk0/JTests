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


import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMaps;

/** The sites' maps as Build uses them: each one's part in the model's questions, and what a test's steps show of the site added to it. */
public interface BuildMaps {

    /** No map: none read, nothing learned. */
    BuildMaps NONE = new BuildMaps() {
        @Override
        public SiteMap forPrompt(String siteId) { return SiteMap.NONE; }

        @Override
        public boolean knows(String siteId, String address) { return true; }

        @Override
        public void learn(String siteId, Credentials login, SiteMaps.Stepped step) {}
    };

    /** The site's map for the model; {@link SiteMap#NONE} when it has none. */
    SiteMap forPrompt(String siteId);

    /** Whether the site's map knows the page at that address. */
    boolean knows(String siteId, String address);

    /** What a step showed of the site, added to its map ({@link SiteMaps#learn}). */
    void learn(String siteId, Credentials login, SiteMaps.Stepped step);

    /** The site's map as its file says it, the user's notes included: what a question in the chat is answered from; empty when it has none. */
    default String text(String siteId) { return ""; }
}
