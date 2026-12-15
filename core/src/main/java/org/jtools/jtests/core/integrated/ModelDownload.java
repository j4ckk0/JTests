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
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Versions;

/**
 * The integrated model downloaded from its authors, when the user asks for it: llama.cpp's release archive from its
 * GitHub release ({@link LlamaCppRelease}), and a GGUF model with its licence from its Hugging Face repository, at a
 * pinned revision. JTests redistributes nothing: it fetches each file where its authors publish it, and takes it only
 * when its SHA-256 is the one of the file JTests was tried with — a file changed since is refused, never run. Over
 * HTTPS only, redirects followed but never to plain HTTP (GitHub and Hugging Face serve their files from their
 * content networks); a test's server on this computer alone is reached over HTTP.
 */
final class ModelDownload {

    /**
     * A model JTests downloads: its name, its file in its repository and size, the SHA-256 of the file and of the
     * repository's LICENSE, the repository's address and the revision they are read at, and the licence's name.
     */
    record Downloadable(String name, String file, long size, String sha256, String licenceSha256, String repository, String revision,
                        String licence) {

        String url() { return repository + "/resolve/" + revision + "/" + file; }

        String licenceUrl() { return repository + "/resolve/" + revision + "/LICENSE"; }
    }

    /** The models JTests downloads: Qwen3-1.7B, 8-bit, the one it is tried with (externals.conf names the same: ModelDownloadTest). */
    static final List<Downloadable> MODELS = List.of(new Downloadable("Qwen3-1.7B", "Qwen3-1.7B-Q8_0.gguf", 1_834_426_016L,
            "061b54daade076b5d3362dac252678d17da8c68f07560be70818cace6590cb1a",
            "5de36594c10839788a8c589443a8ef9d8b8d17c65a1b5807206ae037fc36c6bd",
            "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF", "90862c4b9d2787eaed51d12237eafdfe7c5f6077", "Apache License 2.0"));

    private static final Duration CONNECT = Duration.ofSeconds(30);

    private final ModelInstall job;
    private final HttpClient client;

    ModelDownload(ModelInstall job) {
        this.job = job;
        this.client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(CONNECT).build();
    }

    /** Where a release's archive is downloaded from: its GitHub release (a test gives its own server instead). */
    static Function<LlamaCppRelease, String> fromGitHub() { return LlamaCppRelease::url; }

    /**
     * Downloads that address into that file, the step shown with how far it is, and checks its SHA-256: refused, the
     * file removed, when it is not the one expected.
     *
     * @param size the file's size when it is known, for the progress; 0 to take the server's
     */
    void fetch(String url, Path target, String sha256, String step, long size) throws IOException {
        URI address = URI.create(url);
        checkSafe(address);
        HttpRequest request = HttpRequest.newBuilder(address).header("User-Agent", "JTests/" + Versions.JTESTS).GET().build();
        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException unreachable) {
            throw new JTestsException(address.getHost() + " cannot be reached (" + why(unreachable) + "): is this computer on the internet?");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ModelInstall.Cancelled();
        }
        try (InputStream in = response.body()) {
            checkSafe(response.uri());
            if (response.statusCode() != 200) {
                throw new JTestsException(address.getHost() + " answered " + response.statusCode() + " for " + target.getFileName()
                        + ": try again later.");
            }
            long total = size > 0 ? size : response.headers().firstValueAsLong("Content-Length").orElse(0);
            MessageDigest digest = ModelFiles.sha256();
            try (OutputStream out = Files.newOutputStream(target)) {
                job.copy(in, out, digest, step, total);
            } catch (ModelInstall.Cancelled cancelled) {
                throw cancelled;
            } catch (IOException cut) {
                throw new JTestsException("The download of " + target.getFileName() + " was cut (" + why(cut) + "): try again.");
            }
            if (!ModelFiles.hex(digest).equals(sha256)) {
                Files.deleteIfExists(target);
                throw new JTestsException(target.getFileName() + ", as " + address.getHost() + " serves it now, is not the file JTests was "
                        + "tried with: its SHA-256 differs. JTests takes no other.");
            }
        }
    }

    /** An address JTests downloads from: HTTPS, or a server on this computer — a test's. */
    private static void checkSafe(URI address) {
        if ("https".equals(address.getScheme())) return;
        if ("http".equals(address.getScheme()) && isLoopback(address.getHost())) return;
        throw new JTestsException("JTests downloads over HTTPS only, and " + address + " is not.");
    }

    /** This computer, by its name or a loopback address written out — never looked up. */
    private static boolean isLoopback(String host) {
        return host != null && (host.equals("localhost") || host.startsWith("127.") || host.equals("[::1]") || host.equals("::1"));
    }

    private static String why(IOException failed) {
        return failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
    }
}
