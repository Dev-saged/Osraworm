# code-index (يُولَّد تلقائياً — لا تقرأه كاملاً)

> الاستعمال: `Grep "اسم_الرمز" docs/code-index.md` ثم Read بنطاق أسطر من الملف الناتج.

<!-- repomap:auto:start (tools/repomap.py — لا تعدّل يدوياً) -->
## Code index (auto)
> 44 ملفاً · 3240 سطراً. للتفاصيل: Grep باسم الرمز ثم Read بنطاق أسطر، لا تقرأ الملفات الكبيرة كاملة.
> الأكبر: VoiceService.kt 171 · AgentOrchestrator.kt 162 · HomeScreen.kt 157 · README.md 148 · repomap.py 146 · CommandExecutor.kt 140 · AccessibilityController.kt 136 · SttEngine.kt 134

### ./
- CLAUDE.md (48)
- README.md (148)
- build.gradle.kts (7)
- settings.gradle.kts (18)
- version.json (5)
### .github/workflows/
- apply-to-all-repos.yml (106)
- build.yml (104)
- new-project.yml (95)
- repomap.yml (41)
- unpack-zip.yml (79)
### app/
- build.gradle.kts (79)
### app/src/main/
- AndroidManifest.xml (60)
### app/src/main/java/com/osraworm/
- OsraWormApp.kt (20): OsraWormApp
### app/src/main/java/com/osraworm/data/ai/
- LlmEngine.kt (95): LlmEngine
- SttEngine.kt (134): SttResult, SttEngine, VoskSttEngine, WhisperSttEngine
- TtsEngine.kt (60): TtsEngine
- WakeWordEngine.kt (49): WakeWordEngine
### app/src/main/java/com/osraworm/data/audio/
- AudioRecorder.kt (70): AudioRecorder
### app/src/main/java/com/osraworm/data/device/
- CommandExecutor.kt (140): CommandExecutor
### app/src/main/java/com/osraworm/data/download/
- ModelDownloader.kt (118): ModelDownloader
### app/src/main/java/com/osraworm/data/screen/
- ScreenCaptureManager.kt (132): ScreenCaptureManager
### app/src/main/java/com/osraworm/data/setup/
- ModelSetup.kt (127): ModelSetup
### app/src/main/java/com/osraworm/di/
- AppContainer.kt (90): AppContainer
### app/src/main/java/com/osraworm/domain/
- AgentOrchestrator.kt (162): AgentOrchestrator
- CommandParser.kt (65): CommandParser
- FastCommands.kt (68): FastCommands
### app/src/main/java/com/osraworm/domain/memory/
- AgentMemory.kt (100): AgentMemory
### app/src/main/java/com/osraworm/domain/model/
- AgentModels.kt (53): PipelineState, TranscriptEntry, Speaker, AgentAction, ExecutionResult
### app/src/main/java/com/osraworm/service/
- AccessibilityController.kt (136): AccessibilityController
- OsraAccessibilityService.kt (40): OsraAccessibilityService
- VoiceService.kt (171): VoiceService
### app/src/main/java/com/osraworm/ui/
- HomeScreen.kt (157): HomeScreen
- MainActivity.kt (70): MainActivity
- MainViewModel.kt (57): MainViewModel
### app/src/main/java/com/osraworm/ui/theme/
- Theme.kt (22): OsraWormTheme
### app/src/main/res/drawable/
- ic_launcher_foreground.xml (10)
### app/src/main/res/mipmap-anydpi-v26/
- ic_launcher.xml (6)
### app/src/main/res/values/
- colors.xml (4)
- strings.xml (8)
- themes.xml (6)
### app/src/main/res/xml/
- accessibility_service_config.xml (10)
### docs/
- repo-map.md (17)
### tools/
- repomap.py (146): files, symbols, build, main
- ui_audit.py (107): kt_files, audit, top, render, main
<!-- repomap:auto:end -->
