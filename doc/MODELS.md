# Language models for JTests

JTests asks a language model for each step of a test, and for what a site's pages are for. Once a test is built, it
runs without any model. This page says which model suits your computer, and how to get it: for most, [Ollama](#ollama-a-model-on-your-computer-step-by-step), in three steps. The
links were checked on 2026-12-13.

## Which one?

| Your computer | A good choice |
|---|---|
| No graphics card, 16 GB of memory or more | **Qwen3-1.7B** (`qwen3:1.7b` in [Ollama](#ollama-a-model-on-your-computer-step-by-step)): it answers within JTests' 3-minute limit for each answer. Qwen3-4B may not, on the processor alone. |
| A graphics card with 8 GB or more | **Qwen3-4B** or **Qwen3-8B** (Ollama or a server): better at finding the right element. |
| Online | **Claude**: the best at finding elements and naming pages; what JTests reads of the site goes to Anthropic. |

A small model misses elements at times. Analysing the site first (*Analyse the site*) and writing a step per line
help it the most.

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

## The integrated model: llama.cpp and a GGUF model, for a pack built from this repository

JTests can run a model itself, on the processor, with llama.cpp: nothing leaves the computer. A model JTests runs this
way is a single GGUF file. JTests' archives carry none: a **model pack** brings llama.cpp and Qwen3-1.7B, imported in
JTests.

### The model packs

JTests **publishes no model packs**, nor archives with a model: llama.cpp's server carries a web page of its own,
built from JavaScript libraries (svelte, mermaid, KaTeX, DOMPurify, highlight.js, pdf.js and others), and its CPU
libraries carry Mozilla's llamafile code, whose notices a pack would have to carry. Ollama runs the same model
(below). A pack built from this repository (doc/BUILDING.md) is imported as below.

On Linux, llama.cpp's server also needs these libraries of the system: OpenSSL 3 (`libssl.so.3`, `libcrypto.so.3`)
and libgomp (`libgomp.so.1`). When one is missing, JTests says which as the model starts.

A pack is a folder, `llm/`. Its manifest, `jtests-model-pack.json`, says what it is, the platform it is for, the model
and llama.cpp's build, and every file's SHA-256. [COMPONENTS.md](COMPONENTS.md) says what each part is for, and under
which licence.

### Importing a model

In JTests, *File ▸ Import a model…* (or *Import a model…* in *Language model*): type the file's path, or find it with *Browse…*, which lists the folders
of this computer and the files JTests can import, from your *Downloads* folder on. Then *Import*. JTests reads the file
where it is: a model weighs gigabytes, and never goes through the page.

- **A model pack** is checked before anything of it is kept: made for this computer's platform, every file its manifest
  names there with its SHA-256, and no other. Then it is unpacked into JTests' data folder, `~/.jtests/llm/` (beside
  the workspace: with `--workspace DIR`, `llm/` beside `DIR`), with its licences: llama.cpp's server and libraries
  there, the model in `models/` with its licence beside it (`Qwen3-1.7B-Q8_0-LICENSE`). The llama.cpp of a pack
  imported later replaces the first one's; the models stay.
- **A GGUF model of your own** (`.gguf`: see the table below) is checked to be one — its file begins with `GGUF` — and
  copied into `~/.jtests/llm/models/`. It runs on the llama.cpp a pack brought: import a pack first. **Use only a model
  whose licence allows your use: JTests does not check it.**

The import shows how far it is — copying 2 GB takes a while —, and *Cancel* stops it: nothing of it is kept. A pack or
a file JTests refuses says why. The models imported are listed under *The integrated model*: *Use it* chooses one,
*Delete* deletes it with its licence. A model in `llm/` beside JTests' jar — a 1.2.0 with-model distribution's `llm/`
copied there, or a pack unpacked there by hand — is listed too, and cannot be removed.

### GGUF models

| What | File | Size | Licence | Where |
|---|---|---|---|---|
| Qwen3-1.7B (what a model pack carries) | `Qwen3-1.7B-Q8_0.gguf` | 1.83 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-1.7B-GGUF |
| Qwen3-4B | `Q4_K_M` to `Q8_0` | 2.5 to 4.28 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-4B-GGUF |
| Qwen3-8B | `Q4_K_M` to `Q8_0` | 5.03 to 8.71 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-8B-GGUF |
| llama.cpp, which runs them (the packs carry its build b10896) | `llama-b10896-bin-…` for your system | | MIT | https://github.com/ggml-org/llama.cpp/releases |

Of a GGUF model, `Q4_K_M` is the smallest and fastest file, `Q8_0` the most faithful to the original. Use only a model
whose licence allows your use: Apache 2.0 allows commercial use, with its notice kept. A larger model needs as much
free memory as its file's size, about, and answers more slowly on the processor.

## Names

Qwen is a trademark of Alibaba Cloud, Ollama of Ollama, Claude of Anthropic, Hugging Face of Hugging Face, and
llama.cpp is ggml-org's project. They are named here only to say where a model comes from or what runs it; JTests is
not affiliated with any of them.
