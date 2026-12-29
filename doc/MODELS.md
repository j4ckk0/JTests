# Language models for JTests

JTests asks a language model for each step of a test, and for what a site's pages are for. Once a test is built, it
runs without any model. This page says which model suits your computer, and how to get it: for most, [Ollama](#ollama-a-model-on-your-computer-step-by-step), in three steps. The
links were checked on 2026-12-13.

## Which one?

| Your computer | A good choice |
|---|---|
| No graphics card, 16 GB of memory or more | **Qwen3-1.7B** (`qwen3:1.7b` in [Ollama](#ollama-a-model-on-your-computer-step-by-step)): it answers in a minute or two. A larger model takes several on the processor alone: JTests waits 3 minutes for an answer, up to 7 when the page is long, and gives it the longest pages shortened. |
| A graphics card with 8 GB or more | **Qwen3-4B** or **Qwen3-8B** (Ollama or a server): better at finding the right element. |
| Online | **Claude**: the best at finding elements and naming pages; what JTests reads of the site goes to Anthropic. |

A small model misses elements at times. Analysing the site first (*Analyse the site*) and writing a step per line
help it the most.

A small model also writes on without stopping at times. Each answer has a length it may take, far beyond what it
needs: past it, the model is stopped long before the time JTests waits, and JTests says so: ask again. On a server
other than Ollama, a model's reasoning, when on, counts in that length.

## Ollama: a model on your computer, step by step

Ollama runs models on your computer and serves them to JTests. Nothing leaves the computer.

1. **Install Ollama**, for Linux, Windows or macOS: https://ollama.com/download. Once installed, it runs in the
   background, at `http://127.0.0.1:11434`.
2. **Get the model**: in a terminal (on Windows, PowerShell), type `ollama pull qwen3:1.7b`. It downloads 1.4 GB,
   once; `ollama list` then shows it.
3. **Choose it in JTests**: open *Language model*, and as the provider *Ollama, on this computer*. Its address is
   filled in, and the models Ollama has are listed beneath it: click `qwen3:1.7b`, then **Use this model**.

That is all: Build uses it from the next step on. If JTests says Ollama does not answer, start Ollama again (on
Windows, from the Start menu; on Linux, `ollama serve`). The list beneath the address shows only the models already
pulled: one missing there is to get with `ollama pull` first.

Other Qwen3 models: https://ollama.com/library/qwen3 — `qwen3:4b` (2.5 GB) and `qwen3:8b` (5.2 GB) find the right
element more often, and need a graphics card to answer in time. They are Qwen3's models, under Qwen's Apache 2.0
licence (see the pages above). JTests asks Ollama's qwen3 models to answer without thinking aloud, which makes them
much faster.

## Claude

Online, Claude guides much better than a small model. In *Language model*, choose *Claude (Anthropic)* and give an
API key of your Anthropic account, created at https://console.anthropic.com/settings/keys (or set
`ANTHROPIC_API_KEY` before starting JTests); then **Use this model**. The key stays in JTests' memory, never on disk.
What JTests reads of the site — the pages' structure, the elements a step can act on, the site's map and your notes,
your requests — goes to Anthropic; the site's login never does.

## The integrated model: llama.cpp and a GGUF model, from their authors

JTests can run a model itself, on the processor, with llama.cpp: nothing leaves the computer. A model JTests runs this
way is a single GGUF file. JTests' archives carry neither: they come from their authors.

**Online**, in JTests: *File ▸ Download a model…* (or *Download a model…* in *Language model*). It says what it will
fetch before it does — llama.cpp b10896 for your system from its GitHub release, 17 MB, MIT; Qwen3-1.7B from Qwen's
Hugging Face repository, 1.83 GB, Apache 2.0 —, then fetches them, checks each against the SHA-256 of the file JTests
was tried with, and installs them with their licences. Then *Language model*: *Use it*. llama.cpp is fetched once.

**Offline**, or to choose another model, download them yourself and import them:

1. **llama.cpp**, once: from its release b10896's page, https://github.com/ggml-org/llama.cpp/releases/tag/b10896,
   download the archive for your system — `llama-b10896-bin-ubuntu-x64.tar.gz` on Linux x64,
   `llama-b10896-bin-win-cpu-x64.zip` on Windows x64. Leave it as it is: JTests unpacks it.
2. **A model**: from https://huggingface.co/Qwen/Qwen3-1.7B-GGUF (*Files and versions*), download
   `Qwen3-1.7B-Q8_0.gguf`, 1.83 GB — or another GGUF model of the table below.
3. In JTests, *File ▸ Import a model…*: the llama.cpp archive, then the model. Then *Language model*: *Use it*.

JTests takes llama.cpp's build b10896 only, the one it is tried with: it checks the archive is that release's, by the
SHA-256 the release publishes, and says which to download when it is another. On Linux, llama.cpp's server also needs
these libraries of the system: OpenSSL 3 (`libssl.so.3`, `libcrypto.so.3`) and libgomp (`libgomp.so.1`). When one is
missing, JTests says which as the model starts.

### Importing a model

In JTests, *File ▸ Import a model…* (or *Import a model…* in *Language model*): type the file's path, or find it with *Browse…*, which lists the folders
of this computer and the files JTests can import, from the folder of the path typed, else from your downloads folder
(the one your desktop names, *Téléchargements* on a French Linux). Then *Import*. JTests reads the file
where it is: a model weighs gigabytes, and never goes through the page.

- **llama.cpp's release archive** is checked whole against its release's SHA-256 before anything of it is kept. Then
  of its sixty files, its server and the libraries it loads are unpacked into JTests' data folder, `~/.jtests/llm/`
  (beside the workspace: with `--workspace DIR`, `llm/` beside `DIR`), with llama.cpp's licence and those of what its
  server compiles in, which JTests carries — the archives hold few of them. Imported again, or another build later,
  it replaces the first; the models stay.
- **A GGUF model** (`.gguf`: see the table below) is checked to be one — its file begins with `GGUF` — and copied into
  `~/.jtests/llm/models/`. It runs on llama.cpp: import it first. **Use only a model whose licence allows your use:
  JTests does not check it.**
- **A model pack** (`.tar.gz`, `.zip`), which JTests 1.2 and 1.3 built — llama.cpp and Qwen3-1.7B, with their licences
  and a manifest, `jtests-model-pack.json`, of every file's SHA-256 —, is still imported: checked to be made for this
  platform, every file its manifest names there with its sum and no other, then unpacked the same way. JTests
  **publishes no model packs**: llama.cpp's server carries a web page of its own, built from JavaScript libraries
  (svelte, mermaid, KaTeX, DOMPurify, highlight.js, pdf.js and others), and its CPU libraries carry Mozilla's
  llamafile code, whose notices a pack would have to carry. Downloaded from llama.cpp's own release, they come as its
  authors publish them.

The import shows how far it is — copying 2 GB takes a while —, and *Cancel* stops it: nothing of it is kept. A file
JTests refuses says why. The models imported are listed under *The integrated model*: *Use it* chooses one,
*Delete* deletes it with its licence. A model in `llm/` beside JTests' jar — a 1.2.0 with-model distribution's `llm/`
copied there, or a pack unpacked there by hand — is listed too, and cannot be removed. [COMPONENTS.md](COMPONENTS.md)
says what each file of llama.cpp is for, and under which licence.

### GGUF models

| What | File | Size | Licence | Where |
|---|---|---|---|---|
| Qwen3-1.7B (the one JTests is tried with) | `Qwen3-1.7B-Q8_0.gguf` | 1.83 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-1.7B-GGUF |
| Qwen3-4B | `Q4_K_M` to `Q8_0` | 2.5 to 4.28 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-4B-GGUF |
| Qwen3-8B | `Q4_K_M` to `Q8_0` | 5.03 to 8.71 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-8B-GGUF |
| llama.cpp, which runs them: its build b10896 | `llama-b10896-bin-ubuntu-x64.tar.gz`, `llama-b10896-bin-win-cpu-x64.zip` | 16, 18 MB | MIT | https://github.com/ggml-org/llama.cpp/releases/tag/b10896 |

Of a GGUF model, `Q4_K_M` is the smallest and fastest file, `Q8_0` the most faithful to the original. Use only a model
whose licence allows your use: Apache 2.0 allows commercial use, with its notice kept. A larger model needs as much
free memory as its file's size, about, and answers more slowly on the processor.

## Names

Qwen is a trademark of Alibaba Cloud, Ollama of Ollama, Claude of Anthropic, Hugging Face of Hugging Face, and
llama.cpp is ggml-org's project. They are named here only to say where a model comes from or what runs it; JTests is
not affiliated with any of them.
