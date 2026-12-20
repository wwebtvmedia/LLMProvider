# Google Play Store Listing Information

## App Name
LLM Provider: Local AI Engine (by tree4five)

## Short Description
Pure-Rust local AI engine (GGUF) on device. Fast NEON, embeddings & API.

## Full Description
LLM Provider is a powerful, on-device AI inference engine powered by our pure-Rust RustingStrata engine (`libggufllm.so`). All inference, embeddings, and prompt formatting run 100% locally on your Android phone or tablet with zero cloud dependencies and complete privacy.

**Key Features:**
* **100% Offline Pure-Rust Engine:** Built from the ground up in Rust (no C++ runtime bloat), featuring ARM64 NEON `Q8_K` quantized SIMD kernels, batched prefill, prefix KV-cache reuse, and N-gram speculative decoding.
* **Wide GGUF Compatibility:** Supports Qwen3, Qwen2.5, Qwen3.5, Llama, SmolLM2, Mistral, Gemma, Phi-3, and Nomic-BERT models across 25 GGML quantization formats.
* **Text Embeddings & Soft Prompts:** Turn any supported model into an ultra-fast embedding provider and continue generation directly from quantized int8 embedding vectors via AIDL.
* **Universal AIDL Service:** Other Android apps can bind via standard AIDL (`com.tree4five.gguf.ACTION_LLM_SERVICE`) with zero network overhead.
* **One-Tap Model Presets & Telemetry Dashboard:** Download Qwen3-0.6B, Qwen2.5-0.5B/1.5B, SmolLM2-360M, or nomic-embed with live speed/ETA tracking, atomic verification, and real-time `tok/s` telemetry.

## What's New (2.4.2)
* Incremental native builds: the Rust engine is rebuilt only when its sources change, making updates smaller and installs faster.
* Smoother streaming: tokens are batched into one UI redraw per frame and chat snapshots copy only the changing message.
* Automatic foreground start on launch when a model was already selected, so the engine is ready immediately.
* New device smoke tests covering the JNI library, AIDL service and local GGUF import on phones and emulators.
* Fixed local GGUF import from standard `file:/` URIs as well as `file://` URIs.
* Pure-Rust AIDL inference service optimized for on-device client apps (zero HTTP overhead).
* Dynamic font size controls (A+ / A−) to easily scale LLM response text in real-time.
* Automatic local model auto-discovery: immediately loads existing GGUF models on startup without manual configuration.
* ARM64 DOTPROD SIMD optimization (vdotq_s32) for ultra-fast quantized matrix multiplication on supported processors.

## Tags
AI, Machine Learning, Offline Chat, Rust, GGUF, Embeddings, Privacy, Productivity

## Category
Productivity / Tools

## Content Rating
Everyone (No user-generated content shared online)
