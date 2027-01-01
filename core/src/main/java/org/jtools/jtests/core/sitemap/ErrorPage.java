package org.jtools.jtests.core.sitemap;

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

import java.util.regex.Pattern;

/** The words by which a page tells it is an error, in English and in French: nothing a user goes to. */
final class ErrorPage {

    private static final Pattern WORDS = Pattern.compile("(?iu)(^|\\W)(404|not\\s+found|introuvable|error|erreur|forbidden|unavailable)(\\W|$)");

    private ErrorPage() {}

    static boolean isSaidBy(String text) { return WORDS.matcher(text).find(); }
}
