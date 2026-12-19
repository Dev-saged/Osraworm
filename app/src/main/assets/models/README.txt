Model files are NOT bundled with the source (they are 100MB-2.5GB each).
Download them once and copy to the device, or push with adb:

  adb push llm.gguf  /sdcard/Android/data/com.osraworm/files/models/llm.gguf
  adb push whisper.bin /sdcard/Android/data/com.osraworm/files/models/whisper.bin   (optional)

1. LLM (required), GGUF, Q4_K_M quantization:
   - 4GB RAM devices: Phi-3-mini-4k-instruct-q4_k_m.gguf (~2.3GB)
   - 6GB RAM devices: Llama-3.2-3B-Instruct-Q4_K_M.gguf (~2.0GB)
   Sources: huggingface.co (look for the "gguf" variants by TheBloke / bartowski / ggml-org).

2. Vosk STT (required), streaming speech-to-text:
   - vosk-model-small-en-us-0.15 (~40MB) from alphacephei.com/vosk/models
   - Unzip and rename the folder to "vosk-model", then either:
     a) place it in app/src/main/assets/vosk-model so it installs with the APK, or
     b) push to /data/data/com.osraworm/files/vosk-model via adb (run-as).

3. Whisper (optional, higher accuracy batch STT):
   - ggml-base.bin or ggml-small.bin from huggingface.co/ggerganov/whisper.cpp
   - Copy to .../files/models/whisper.bin

Recommended memory budget on a 4GB device:
   LLM (mmap, Q4_K_M)  ~2.3GB mapped, ~1.5-2GB resident
   Vosk small          ~50MB
   Whisper base        ~150MB (only when used)
   App + OS headroom   ~1.5GB
