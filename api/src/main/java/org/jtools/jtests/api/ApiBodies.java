package org.jtools.jtests.api;

/*-
 * #%L
 * JTests API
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

/** What every endpoint reads of a JSON body: a string, a list of strings, a whole number, a flag — anything else is a 400. */
final class ApiBodies {

    private ApiBodies() {}

    /** A string field, empty when absent. */
    static String text(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) return "";
        if (value instanceof String text) return text;
        throw new IllegalArgumentException(key + ": a string");
    }

    static List<String> texts(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) return List.of();
        if (value instanceof List<?> list && list.stream().allMatch(String.class::isInstance)) return list.stream().map(String.class::cast).toList();
        throw new IllegalArgumentException(key + ": a list of strings");
    }

    /** A whole number — a step's —: required. */
    static int number(Map<String, Object> body, String key) {
        if (body.get(key) instanceof Number number && number.doubleValue() == number.intValue()) return number.intValue();
        throw new IllegalArgumentException(key + ": a whole number");
    }

    static boolean flag(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) return false;
        if (value instanceof Boolean flag) return flag;
        throw new IllegalArgumentException(key + ": true or false");
    }
}
