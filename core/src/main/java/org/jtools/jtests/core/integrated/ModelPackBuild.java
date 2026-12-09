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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The build's side of the model packs (app/pom.xml, profile {@code dist-model}): writes each platform's manifest, from
 * the folder the build gathered that pack's llama.cpp and licences in, and the model every pack carries beside them —
 * hashed once, and checked against externals.conf's {@code MODEL_SHA256}: a pack never carries weights other than those
 * scripts/linux/setup.sh checked. llama.cpp's release and the model's source are read in externals.conf too, where the
 * versions are said once. The manifest is written by the class that reads it ({@link ModelPack}), so that what the
 * build writes is what the import accepts.
 *
 * <pre>
 * ModelPackBuild &lt;externals.conf&gt; &lt;JTests version&gt; &lt;model name&gt; &lt;model file&gt; &lt;its name in the pack&gt; &lt;platform&gt;=&lt;folder&gt;...
 * </pre>
 */
public final class ModelPackBuild {

    private ModelPackBuild() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 6) {
            throw new IllegalArgumentException("ModelPackBuild <externals.conf> <version> <model name> <model file> <model's name in the pack> <platform>=<folder>...");
        }
        Map<String, String> externals = externals(Path.of(args[0]));
        Path model = Path.of(args[3]);
        String modelFile = args[4];
        String modelUrl = required(externals, "MODEL");
        if (!modelUrl.endsWith("/" + modelFile)) throw new IllegalStateException("externals.conf's MODEL is not " + modelFile + ": " + modelUrl);
        String modelSum = sha256(model);
        String expected = required(externals, "MODEL_SHA256").toLowerCase(java.util.Locale.ROOT);
        if (!modelSum.equals(expected)) throw new IllegalStateException(model + " is not the model externals.conf names: its SHA-256 is " + modelSum + ", not " + expected);
        String modelSource = modelUrl.contains("/resolve/") ? modelUrl.substring(0, modelUrl.indexOf("/resolve/")) : modelUrl;
        for (int i = 5; i < args.length; i++) {
            String[] platformFolder = args[i].split("=", 2);
            String platform = platformFolder[0];
            Path folder = Path.of(platformFolder[1]);
            String llamaUrl = required(externals, "LLM_" + platform.toUpperCase(java.util.Locale.ROOT));
            String build = release(llamaUrl);
            ModelPack pack = manifest(folder, args[1], platform, args[2], modelFile, modelSum, build, modelSource,
                    "https://github.com/ggml-org/llama.cpp/releases/tag/" + build);
            Files.writeString(folder.resolve(ModelPack.MANIFEST), pack.json(), StandardCharsets.UTF_8);
            System.out.println("== " + folder.resolve(ModelPack.MANIFEST) + ": " + pack.files().size() + " files, " + pack.links().size() + " links");
        }
    }

    /**
     * The manifest of a pack gathered in that folder, the model beside it at {@code models/<modelFile>}: each file with
     * its SHA-256, each symbolic link with its target, the licences — {@code LICENSE*} and {@code *-LICENSE} —, checked
     * as the import reads it.
     */
    static ModelPack manifest(Path folder, String version, String platform, String modelName, String modelFile, String modelSum,
                              String build, String modelSource, String llamaSource) throws IOException {
        Map<String, String> files = new TreeMap<>(), links = new TreeMap<>();
        List<String> licences = new ArrayList<>();
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path path : all.sorted().toList()) {
                String relative = folder.relativize(path).toString().replace('\\', '/');
                if (relative.isEmpty() || relative.equals(ModelPack.MANIFEST)) continue;
                if (Files.isSymbolicLink(path)) {
                    links.put(relative, Files.readSymbolicLink(path).toString());
                } else if (Files.isRegularFile(path)) {
                    files.put(relative, sha256(path));
                    String name = path.getFileName().toString();
                    if (name.startsWith("LICENSE") || name.endsWith(IntegratedModels.LICENCE)) licences.add(relative);
                }
            }
        }
        String inPack = ModelPack.MODELS + modelFile;
        files.put(inPack, modelSum);
        String server = platform.equals("windows") ? "llama-server.exe" : "llama-server";
        ModelPack pack = new ModelPack(version, platform,
                new ModelPack.Model(modelName, inPack, IntegratedModels.licenceOf(Path.of(inPack)).toString().replace('\\', '/'), modelSource),
                new ModelPack.LlamaCpp(build, server, "LICENSE", llamaSource), licences, files, links);
        return ModelPack.read(pack.json());
    }

    /** llama.cpp's release in its download's address: {@code b10896} in {@code …/releases/download/b10896/…}. */
    static String release(String url) {
        String marker = "/releases/download/";
        int at = url.indexOf(marker);
        if (at < 0) throw new IllegalStateException("not a llama.cpp release's download: " + url);
        String rest = url.substring(at + marker.length());
        return rest.substring(0, rest.indexOf('/'));
    }

    /** externals.conf's KEY=VALUE lines. */
    static Map<String, String> externals(Path file) throws IOException {
        Map<String, String> values = new HashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String text = line.strip();
            int equals = text.indexOf('=');
            if (text.startsWith("#") || equals <= 0) continue;
            values.put(text.substring(0, equals).strip(), text.substring(equals + 1).strip());
        }
        return values;
    }

    private static String required(Map<String, String> externals, String key) {
        String value = externals.get(key);
        if (value == null || value.isEmpty()) throw new IllegalStateException("externals.conf names no " + key);
        return value;
    }

    static String sha256(Path file) throws IOException {
        MessageDigest digest = ModelImport.sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 20];
            int read;
            while ((read = in.read(buffer)) >= 0) digest.update(buffer, 0, read);
        }
        return ModelImport.hex(digest);
    }
}
