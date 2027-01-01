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

import java.util.List;
import java.util.Map;

import com.microsoft.playwright.Locator;

import org.jtools.jtests.core.port.Browser.FieldLimits;

/**
 * What a field accepts, read from the element itself: the attributes the page gives it ({@code type}, {@code required},
 * {@code min}, {@code max}, {@code step}, {@code minlength}, {@code maxlength}, {@code pattern}) and a list's options —
 * never its value. A field is secret as "Let me show you" holds one: a password, a one-time code, a card's details, and
 * a file too.
 */
final class FieldReader {

    private static final String SCRIPT = """
            (e) => {
              const attribute = (name) => e.getAttribute(name) || '';
              const length = (name) => (e.hasAttribute(name) && /^\\d+$/.test(e.getAttribute(name)) ? Number(e.getAttribute(name)) : -1);
              const role = e.getAttribute('role') || ({SELECT: 'combobox', TEXTAREA: 'textbox'})[e.tagName]
                || (e.tagName === 'INPUT' ? ({checkbox: 'checkbox', radio: 'radio', number: 'spinbutton', range: 'slider'})[e.type] || 'textbox' : 'element');
              // a text of several lines, where Enter starts a line rather than sending the form
              const type = e.tagName === 'TEXTAREA' ? 'textarea' : e.tagName === 'INPUT' && !['text', 'search'].includes(e.type) ? e.type : '';
              const secret = e.type === 'password' || e.type === 'file' || /password|one-time-code|cc-/.test(attribute('autocomplete'));
              return {
                control: role, type, required: !!(e.required || attribute('aria-required') === 'true'),
                min: attribute('min'), max: attribute('max'), step: attribute('step'),
                minLength: length('minlength'), maxLength: length('maxlength'), pattern: attribute('pattern'),
                options: e.tagName === 'SELECT' ? [...e.options].map((option) => (option.label || option.text || '').trim()).filter((label) => label) : [],
                secret,
              };
            }
            """;

    private FieldReader() {}

    /** The limits of the element the locator finds. */
    static FieldLimits limits(Locator field) {
        Map<?, ?> read = (Map<?, ?>) field.evaluate(SCRIPT);
        List<String> options = read.get("options") instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of();
        return new FieldLimits(text(read, "control"), text(read, "type"), Boolean.TRUE.equals(read.get("required")), text(read, "min"),
                text(read, "max"), text(read, "step"), number(read, "minLength"), number(read, "maxLength"), text(read, "pattern"), options,
                Boolean.TRUE.equals(read.get("secret")));
    }

    private static String text(Map<?, ?> read, String key) {
        return read.get(key) instanceof String text ? text : "";
    }

    private static int number(Map<?, ?> read, String key) {
        return read.get(key) instanceof Number number ? number.intValue() : -1;
    }
}
