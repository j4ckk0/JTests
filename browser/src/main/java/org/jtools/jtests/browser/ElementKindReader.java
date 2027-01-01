package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.util.Map;

import com.microsoft.playwright.Locator;

import org.jtools.jtests.core.port.Browser.ElementKind;

/**
 * What an element is, read from the element Playwright would act on: a fill, a choice or a tick aimed at a label, or at
 * a text in it, goes to the field it labels, and one aimed at a text in a button goes to the button.
 */
final class ElementKindReader {

    private static final String SCRIPT = """
            (found) => {
              let e = found;
              const isField = (one) => one.matches('input, textarea, select') || one.isContentEditable;
              if (!isField(e)) e = e.closest('button, [role=button], [role=checkbox], [role=radio]') || e;
              if (!isField(e) && !e.matches('a, button, [role=link], [role=button], [role=checkbox], [role=radio]')) {
                const label = e.closest('label');
                if (label && label.control) e = label.control;
              }
              const tag = e.tagName.toLowerCase();
              return { tag, type: tag === 'input' ? e.type : '', role: e.getAttribute('role') || '', editable: !!e.isContentEditable };
            }""";

    private ElementKindReader() {}

    /** The kind of the element the locator finds. */
    static ElementKind kindOf(Locator element) {
        Map<?, ?> read = (Map<?, ?>) element.evaluate(SCRIPT);
        return new ElementKind(String.valueOf(read.get("tag")), String.valueOf(read.get("type")), String.valueOf(read.get("role")),
                Boolean.TRUE.equals(read.get("editable")));
    }
}
