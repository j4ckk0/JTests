package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.integrated.ModelPack;
import org.junit.jupiter.api.Test;

/**
 * A model pack is named in places that must agree — jtools.conf's PACKAGE_ARCHIVES, which scripts/linux/package.sh
 * checks the archives against; the assemblies' ids, which name them; app/pom.xml's model, and externals.conf's MODEL,
 * which ModelPackBuild checks the weights against — and is llm/ with its manifest first. The tests run from the root
 * of the repository; the packs themselves are made by a build with -Pdist-model.
 */
class ModelPacksTest {

    private static String between(String text, String start, String end) {
        int from = text.indexOf(start);
        assertTrue(from >= 0, "no " + start);
        return text.substring(from + start.length(), text.indexOf(end, from)).strip();
    }

    @Test
    void jtoolsConfNamesTheArchivesTheAssembliesMake() throws Exception {
        Matcher archives = Pattern.compile("(?m)^PACKAGE_ARCHIVES=with-model (.+)$").matcher(Files.readString(Path.of("jtools.conf")));
        assertTrue(archives.find(), "jtools.conf: no PACKAGE_ARCHIVES for --with-model");
        List<String> made = new ArrayList<>();
        for (String platform : List.of("linux", "windows")) {
            String assembly = Files.readString(Path.of("app/src/assembly/model-pack-" + platform + ".xml"));
            made.add("-" + between(assembly, "<id>", "</id>") + "." + between(assembly, "<format>", "</format>"));
            assertTrue(assembly.contains("<baseDirectory>llm</baseDirectory>"), "a pack is llm/, as the import reads it");
            assertTrue(assembly.indexOf(ModelPack.MANIFEST) < assembly.indexOf("model.gguf</source>"), "the manifest before the model");
        }
        assertEquals(List.of(archives.group(1).strip().split(" +")), made);
        assertTrue(Files.readString(Path.of("app/pom.xml")).contains("<descriptor>src/assembly/model-pack-linux.xml</descriptor>"));
    }

    /**
     * Each pack carries the licence of what llama.cpp's server compiles in, as llama.cpp's own llama command embeds
     * them: cpp-httplib and nlohmann/json, and on Windows BoringSSL. externals.conf names where setup downloads each.
     */
    @Test
    void eachPackCarriesTheLicencesOfWhatLlamaCppCompilesIn() throws Exception {
        String pom = Files.readString(Path.of("app/pom.xml")), externals = Files.readString(Path.of("externals.conf"));
        for (String licence : List.of("LICENSE", "LICENSE-cpp-httplib", "LICENSE-jsonhpp", "LICENSE-BoringSSL")) {
            List<String> platforms = licence.equals("LICENSE-BoringSSL") ? List.of("windows") : List.of("linux", "windows");
            for (String platform : platforms) {
                String copy = "<copy file=\"${jtests.dist.archives}/llm-" + licence + "\" tofile=\"${jtests.pack.work}/" + platform + "/" + licence + "\"/>";
                assertTrue(pom.contains(copy), "the " + platform + " pack carries " + licence);
            }
            assertTrue(pom.contains("<available file=\"${jtests.dist.archives}/llm-" + licence + "\"/>"), "the build refuses to go without " + licence);
        }
        for (String variable : List.of("LLM_LICENSE", "LLM_LICENSE_HTTPLIB", "LLM_LICENSE_JSON", "LLM_LICENSE_BORINGSSL")) {
            assertTrue(Pattern.compile("(?m)^" + variable + "=https://\\S+$").matcher(externals).find(), "externals.conf: " + variable);
            assertTrue(Files.readString(Path.of("scripts/linux/setup.local.sh")).contains("$" + variable + "\""), "setup downloads " + variable);
            assertTrue(Files.readString(Path.of("scripts/windows/setup.local.bat")).contains("%" + variable + "%"), "its Windows twin too: " + variable);
        }
    }

    @Test
    void thePacksModelIsTheOneExternalsConfNames() throws Exception {
        String pom = Files.readString(Path.of("app/pom.xml"));
        String file = between(pom, "<jtests.pack.modelFile>", "</jtests.pack.modelFile>");
        String name = between(pom, "<jtests.pack.model>", "</jtests.pack.model>");
        assertTrue(Pattern.compile("(?m)^MODEL=\\S+/" + Pattern.quote(file) + "$").matcher(Files.readString(Path.of("externals.conf"))).find(),
                "externals.conf's MODEL is " + file);
        assertTrue(Files.readString(Path.of("jtools.conf")).contains("-model-" + name.toLowerCase(Locale.ROOT) + "-linux.tar.gz"),
                "the packs are named after their model");
    }
}
