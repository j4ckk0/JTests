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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jtools.framework.support.Json;
import org.jtools.framework.support.Texts;

/**
 * A sentence as a file keeps it — its key, count and values, or its words — so that one read back is said in the page's
 * language as it was when it was said. A file is not trusted: a key JTests has no sentence for, or a shape it does not
 * know, reads as the English words kept beside it.
 */
public final class SaidJson {

    /** As deep as JTests nests its sentences, with room: a file nesting deeper is not one JTests wrote. */
    private static final int DEEPEST = 8;

    private SaidJson() {}

    public static Map<String, Object> write(Said said) {
        Map<String, Object> json = Json.obj();
        if (said.key() != null) json.put("key", said.key());
        if (said.count() != null) json.put("count", said.count());
        if (said.text() != null) json.put("text", said.text());
        if (!said.values().isEmpty()) {
            json.put("values", said.values().stream().map(value -> value instanceof Said nested ? write(nested)
                    : value instanceof Number number ? number : String.valueOf(value)).toList());
        }
        return json;
    }

    /** The sentence kept, or {@code english} said as it is when what was kept is not one JTests can say. */
    public static Said read(Object json, String english) {
        Said said = sentence(json, 0);
        return said != null ? said : english == null || english.isEmpty() ? Said.NOTHING : Said.asIs(english);
    }

    private static Said sentence(Object json, int depth) {
        if (!(json instanceof Map<?, ?> map) || depth > DEEPEST) return null;
        List<Object> values = new ArrayList<>();
        if (map.get("values") instanceof List<?> listed) {
            for (Object value : listed) {
                if (value instanceof Map<?, ?>) {
                    Said nested = sentence(value, depth + 1);
                    if (nested == null) return null;
                    values.add(nested);
                } else if (value instanceof Number || value instanceof String) {
                    values.add(value);
                } else {
                    return null;
                }
            }
        }
        Texts english = Said.SENTENCES.of(Said.SENTENCES.defaultLanguage());
        if (map.get("key") instanceof String key) {
            if (map.get("count") instanceof Number count) {
                return english.has(key + ".other") ? new Said(key, count.intValue(), null, values) : null;
            }
            return english.has(key) ? new Said(key, null, null, values) : null;
        }
        return map.get("text") instanceof String text ? new Said(null, null, text, values) : null;
    }
}
