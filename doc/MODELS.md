# Language models for JTests

JTests asks a language model for each step of a test, and for what a site's pages are for. Once a test is built, it
runs without any model. This page says where to get a model, and which one suits your computer. The links were
checked on 2026-12-09.

## Which one?

| Your computer | A good choice |
|---|---|
| No graphics card, 16 GB of memory or more | **Qwen3-1.7B** (the integrated model, from its model pack; or `qwen3:1.7b` in Ollama): it answers within JTests' 3-minute limit for each answer. Qwen3-4B may not, on the processor alone. |
| A graphics card with 8 GB or more | **Qwen3-4B** or **Qwen3-8B** (Ollama or a server): better at finding the right element. |
| Online | **Claude**: the best at finding elements and naming pages; what JTests reads of the site goes to Anthropic. |

A small model misses elements at times. Analysing the site first (*Analyse the site*) and writing a step per line
help it the most.

## The integrated model: llama.cpp and a GGUF model

JTests can run a model itself, on the processor, with llama.cpp: nothing leaves the computer. A model JTests runs this
way is a single GGUF file. JTests' archives carry none: a **model pack** brings llama.cpp and Qwen3-1.7B, downloaded
apart from JTests, then imported in it.

### The model packs

They are **not published yet**. llama.cpp's server carries a web page of its own, built from JavaScript libraries
(svelte, mermaid, KaTeX, DOMPurify, highlight.js, pdf.js and others), and its CPU libraries carry Mozilla's llamafile
code: a pack is published once it carries every notice their licences ask for. They will be on JTests' releases page,
beside the archives: https://github.com/j4ckk0/JTests/releases. Meanwhile, Ollama runs the same model (below).

| Pack | For | Size | What it holds |
|---|---|---|---|
| `jtests-<version>-model-qwen3-1.7b-linux.tar.gz` | Linux x64 | about 1.8 GB | llama.cpp's server (its build b10896) and the libraries it loads; Qwen3-1.7B, `models/Qwen3-1.7B-Q8_0.gguf`; their licences, with those of what llama.cpp compiles in (cpp-httplib, nlohmann/json); `jtests-model-pack.json` |
| `jtests-<version>-model-qwen3-1.7b-windows.zip` | Windows x64 | about 1.8 GB | the same for Windows, with the OpenMP runtime of LLVM that llama.cpp's build loads, and BoringSSL compiled in, each with its licence |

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
| Qwen3-1.7B (what the model packs carry) | `Qwen3-1.7B-Q8_0.gguf` | 1.83 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-1.7B-GGUF |
| Qwen3-4B | `Q4_K_M` to `Q8_0` | 2.5 to 4.28 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-4B-GGUF |
| Qwen3-8B | `Q4_K_M` to `Q8_0` | 5.03 to 8.71 GB | Apache 2.0 | https://huggingface.co/Qwen/Qwen3-8B-GGUF |
| llama.cpp, which runs them (the packs carry its build b10896) | `llama-b10896-bin-…` for your system | | MIT | https://github.com/ggml-org/llama.cpp/releases |

Of a GGUF model, `Q4_K_M` is the smallest and fastest file, `Q8_0` the most faithful to the original. Use only a model
whose licence allows your use: Apache 2.0 allows commercial use, with its notice kept. A larger model needs as much
free memory as its file's size, about, and answers more slowly on the processor.

## Ollama

Ollama runs models on your computer and serves them to JTests (*Language model ▸ Ollama*, at
`http://127.0.0.1:11434`).

- Ollama itself, for Linux, Windows and macOS: https://ollama.com/download
- The Qwen3 models it offers: https://ollama.com/library/qwen3 — among them `qwen3:1.7b` (1.4 GB), `qwen3:4b`
  (2.5 GB) and `qwen3:8b` (5.2 GB). They are Qwen3's models, under Qwen's Apache 2.0 licence (see the pages above).

Then, in a terminal: `ollama pull qwen3:1.7b`, and choose it in *Language model*. JTests asks Ollama's qwen3 models to
answer without thinking aloud, which makes them much faster.

## Claude

*Language model ▸ Claude* asks for an API key of your Anthropic account (or reads `ANTHROPIC_API_KEY`). The key stays
in JTests' memory, never on disk.

## Names

Qwen is a trademark of Alibaba Cloud, Ollama of Ollama, Claude of Anthropic, Hugging Face of Hugging Face, and
llama.cpp is ggml-org's project. They are named here only to say where a model comes from or what runs it; JTests is
not affiliated with any of them.
