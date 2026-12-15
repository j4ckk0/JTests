package org.jtools.jtests.core.integrated;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.workbench.RunnableParts.Platform;

/**
 * A model pack's manifest, {@value #MANIFEST} at the root of the pack — its {@code llm/} folder, which the import
 * unpacks into JTests' data folder as it is: what the pack is, the platform its llama.cpp was built for, the model it
 * carries and llama.cpp's build, each with its licence, the SHA-256 of every file, and the symbolic links of llama.cpp's
 * Linux libraries. The build writes it ({@link ModelPackBuild}); the import ({@link ModelInstall}) reads it as it reads
 * any file it did not write — every path checked before it becomes one, every file against its sum. llama.cpp
 * installed from its own release's archive ({@link LlamaCppRelease}) is written down the same way, as a pack with no
 * model: the next install reads it to know which files to replace.
 *
 * @param jtests   the JTests version whose build made the pack
 * @param platform the platform llama.cpp's server runs on, as a distribution's name says it: {@code linux}, {@code windows}
 * @param model    the model it carries; null for llama.cpp alone
 * @param files    each file of the pack, by its path in it ({@code /} between folders), and its SHA-256 in hexadecimal
 * @param links    each symbolic link, by its path, and the file beside it it names
 * @param licences the licence texts the pack carries, by their paths
 */
public record ModelPack(String jtests, String platform, Model model, LlamaCpp llamaCpp, List<String> licences,
                        Map<String, String> files, Map<String, String> links) {

    /** The manifest's name, at the root of a pack. */
    public static final String MANIFEST = "jtests-model-pack.json";
    static final String FORMAT = "jtests-model-pack";
    /** The manifest's format this JTests reads, and writes. */
    static final int VERSION = 1;
    static final String ABOUT = "A JTests model pack: llama.cpp's server for one platform and a GGUF language model, each with its "
            + "licence. Import it in JTests (File > Import a model...): JTests checks every file against its SHA-256 below.";
    /** The folder of a pack's models, as of JTests' data folder. */
    static final String MODELS = "models/";

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    /** A path segment of a pack: a plain file name, nothing a file system would read otherwise. */
    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9._+-]{1,128}");

    /** The model a pack carries: its name as people say it, its file and licence in the pack, and where it comes from. */
    public record Model(String name, String file, String licence, String source) {}

    /** The llama.cpp a pack carries: its release ({@code b10896}), its server's and licence's paths, and where it comes from. */
    public record LlamaCpp(String build, String server, String licence, String source) {}

    public ModelPack {
        Objects.requireNonNull(llamaCpp, "llamaCpp");
        licences = List.copyOf(licences);
        files = java.util.Collections.unmodifiableMap(new TreeMap<>(files));
        links = java.util.Collections.unmodifiableMap(new TreeMap<>(links));
    }

    /** The model's file name, as JTests lists it once imported: {@code Qwen3-1.7B-Q8_0.gguf}; empty for llama.cpp alone. */
    public String modelName() { return model == null ? "" : model.file().substring(MODELS.length()); }

    /** Refuses a pack built for another platform than the one this JTests runs on. */
    void checkPlatform(Platform current) {
        if (current != null && current.id().equals(platform)) return;
        String here = current == null ? "a platform no model pack is built for" : current.shown();
        throw new JTestsException("This model pack is for " + shown(platform) + ", and this JTests runs on " + here
                + ": take the pack made for " + (current == null ? "your platform" : current.shown()) + ".");
    }

    /** The paths of the pack's llama.cpp — all but its models and their licences —: those the next pack's llama.cpp replaces. */
    List<String> llamaCppPaths() {
        List<String> paths = new ArrayList<>();
        for (String path : files.keySet()) if (!path.startsWith(MODELS)) paths.add(path);
        for (String path : links.keySet()) if (!path.startsWith(MODELS)) paths.add(path);
        return paths;
    }

    /** The manifest's text: readable JSON, a field per line, the files in order. */
    String json() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("format", FORMAT);
        json.put("formatVersion", VERSION);
        json.put("about", ABOUT);
        json.put("jtests", jtests);
        json.put("platform", platform);
        if (model != null) {
            Map<String, Object> modelJson = new LinkedHashMap<>();
            modelJson.put("name", model.name());
            modelJson.put("file", model.file());
            modelJson.put("licence", model.licence());
            modelJson.put("source", model.source());
            json.put("model", modelJson);
        }
        Map<String, Object> llamaJson = new LinkedHashMap<>();
        llamaJson.put("build", llamaCpp.build());
        llamaJson.put("server", llamaCpp.server());
        llamaJson.put("licence", llamaCpp.licence());
        llamaJson.put("source", llamaCpp.source());
        json.put("llamaCpp", llamaJson);
        json.put("licences", licences);
        json.put("files", files);
        json.put("links", links);
        StringBuilder text = new StringBuilder();
        pretty(text, json, "");
        return text.append('\n').toString();
    }

    /**
     * A manifest's text, checked as a whole — refused, with why, when it is not one this JTests reads: every path a
     * plain relative one, every sum a SHA-256, the model, if any, a GGUF file of {@code models/}, each file it names in its
     * files, each link naming a file beside it.
     */
    static ModelPack read(String text) {
        Object parsed;
        try {
            parsed = Json.parse(text.strip());
        } catch (IllegalArgumentException | StackOverflowError notJson) {
            throw refused("its " + MANIFEST + " is not JSON.");
        }
        if (!(parsed instanceof Map<?, ?> json) || !FORMAT.equals(json.get("format"))) {
            throw refused("its " + MANIFEST + " does not say \"format\": \"" + FORMAT + "\".");
        }
        if (!(json.get("formatVersion") instanceof Number version) || version.doubleValue() != Math.rint(version.doubleValue()) || version.intValue() < 1) {
            throw refused("its manifest's \"formatVersion\" is not a version.");
        }
        if (version.intValue() > VERSION) {
            throw new JTestsException("This model pack was made for a newer JTests (its format " + version.intValue() + "; this JTests reads "
                    + VERSION + "): update JTests to import it.");
        }
        Map<?, ?> model = json.containsKey("model") ? object(json, "model") : null, llama = object(json, "llamaCpp");
        ModelPack pack = new ModelPack(string(json, "jtests"), required(json, "platform"), model == null ? null
                : new Model(required(model, "name"), required(model, "file"), required(model, "licence"), string(model, "source")),
                new LlamaCpp(required(llama, "build"), required(llama, "server"), required(llama, "licence"), string(llama, "source")),
                strings(json, "licences"), stringMap(json, "files"), stringMap(json, "links"));
        pack.check();
        return pack;
    }

    /** What a manifest must hold to be imported, beyond its shape. */
    private void check() {
        for (Map.Entry<String, String> file : files.entrySet()) {
            checkPath(file.getKey());
            if (!SHA256.matcher(file.getValue()).matches()) throw refused("its manifest gives " + file.getKey() + " a SHA-256 that is not one.");
        }
        if (files.containsKey(MANIFEST)) throw refused("its manifest names itself among its files.");
        for (Map.Entry<String, String> link : links.entrySet()) {
            checkPath(link.getKey());
            String target = link.getValue();
            if (!SEGMENT.matcher(target).matches() || target.equals(".") || target.equals("..")) {
                throw refused("its link " + link.getKey() + " names " + target + ", not a file beside it.");
            }
            String beside = parentOf(link.getKey()) + target;
            if (!files.containsKey(beside) && !links.containsKey(beside)) throw refused("its link " + link.getKey() + " names " + target + ", which it does not hold.");
            if (files.containsKey(link.getKey())) throw refused("its manifest names " + link.getKey() + " both a file and a link.");
        }
        List<String> named = new ArrayList<>(List.of(llamaCpp.server(), llamaCpp.licence()));
        if (model != null) {
            if (!model.file().startsWith(MODELS) || model.file().indexOf('/', MODELS.length()) >= 0 || !model.file().endsWith(IntegratedModels.GGUF)) {
                throw refused("its model, " + model.file() + ", is not a .gguf file of its models/ folder.");
            }
            named.addAll(List.of(model.file(), model.licence()));
        }
        for (String path : named) {
            if (!files.containsKey(path)) throw refused("its manifest names " + path + " without giving its SHA-256.");
        }
        for (String licence : licences) {
            if (!files.containsKey(licence)) throw refused("its manifest names the licence " + licence + " without giving its SHA-256.");
        }
        if (llamaCpp.server().contains("/")) throw refused("its llama.cpp server, " + llamaCpp.server() + ", is not at its root.");
    }

    /** A path of the pack: plain segments, relative, none of them a way out. */
    static void checkPath(String path) {
        if (path.isEmpty() || path.length() > 512) throw refused("it names a path that is empty or too long.");
        for (String segment : path.split("/", -1)) {
            if (!SEGMENT.matcher(segment).matches() || segment.equals(".") || segment.equals("..")) {
                throw refused("it names " + path + ", which is not a plain path inside the pack.");
            }
        }
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash + 1);
    }

    private static String shown(String platform) {
        for (Platform known : Platform.values()) if (known.id().equals(platform)) return known.shown();
        return "\"" + platform + "\"";
    }

    private static Map<?, ?> object(Map<?, ?> json, String key) {
        if (json.get(key) instanceof Map<?, ?> object) return object;
        throw refused("its manifest has no \"" + key + "\".");
    }

    private static String string(Map<?, ?> json, String key) { return json.get(key) instanceof String text ? text : ""; }

    private static String required(Map<?, ?> json, String key) {
        String value = string(json, key);
        if (value.isBlank()) throw refused("its manifest has no \"" + key + "\".");
        return value;
    }

    private static List<String> strings(Map<?, ?> json, String key) {
        Object value = json.get(key);
        if (value == null) return List.of();
        if (value instanceof List<?> list && list.stream().allMatch(String.class::isInstance)) return list.stream().map(String.class::cast).toList();
        throw refused("its manifest's \"" + key + "\" is not a list of names.");
    }

    private static Map<String, String> stringMap(Map<?, ?> json, String key) {
        Object value = json.get(key);
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> map)) throw refused("its manifest's \"" + key + "\" is not an object.");
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getValue() instanceof String text)) throw refused("its manifest's \"" + key + "\" holds a value that is not a text.");
            out.put(String.valueOf(entry.getKey()), text);
        }
        return out;
    }

    /** A file that is no model pack, or not one JTests can import: why, for the person. */
    static JTestsException refused(String why) {
        return new JTestsException("This is not a model pack JTests can import: " + why);
    }

    /** JSON with each object's fields and each list's items on lines of their own, indented. */
    private static void pretty(StringBuilder out, Object value, String indent) {
        String inner = indent + "  ";
        if (value instanceof Map<?, ?> map && !map.isEmpty()) {
            out.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> field : map.entrySet()) {
                out.append(inner).append(Json.string(String.valueOf(field.getKey()))).append(": ");
                pretty(out, field.getValue(), inner);
                out.append(++i < map.size() ? ",\n" : "\n");
            }
            out.append(indent).append('}');
        } else if (value instanceof List<?> list && !list.isEmpty()) {
            out.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                out.append(inner);
                pretty(out, list.get(i), inner);
                out.append(i + 1 < list.size() ? ",\n" : "\n");
            }
            out.append(indent).append(']');
        } else {
            Json.write(out, value);
        }
    }
}
