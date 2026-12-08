package dev.capcap.mobile.core.model

enum class Transcriber(val title: String) {
    GEMINI("Giọng nói • Gemini (miễn phí)"),
    WHISPER("Giọng nói • Whisper (OpenAI, trả phí)"),
    OCR("Chữ trên hình • OCR (trên máy)")
}

enum class TranslatorKind(val title: String) { OPENAI("OpenAI"), GEMINI("Gemini"), DEVICE("Trên máy"), NONE("Không dịch") }

enum class VoiceMode(val title: String) {
    OPENAI("Giọng AI (OpenAI)"),
    FPT("Giọng FPT.AI (miễn phí)"),
    OFFLINE("Giọng Android"),
    NONE("Không lồng tiếng")
}

data class ProjectOptions(
    val transcriber: Transcriber = Transcriber.GEMINI,
    val ocrLanguage: Int = 0,
    val ocrRegion: Int = 0,
    val translator: TranslatorKind = TranslatorKind.OPENAI,
    val sourceLanguage: String = "en",
    val voice: VoiceMode = VoiceMode.OPENAI,
    val voiceSpeed: Float = 1.0f,
    val burnSubtitles: Boolean = true,
    val captionSize: Int = 32,
    val captionColor: Int = 0,
    val captionPosition: Int = 0,
    val captionBackground: Boolean = true,
    val originalVolume: Int = 25,
    val voiceVolume: Int = 100,
    val duck: Boolean = false,
    val height: Int = 0
) {
    fun encode(): String = listOf(
        "transcriber" to transcriber.name, "ocrLanguage" to ocrLanguage, "ocrRegion" to ocrRegion,
        "translator" to translator.name, "sourceLanguage" to sourceLanguage, "voice" to voice.name,
        "voiceSpeed" to voiceSpeed, "burnSubtitles" to burnSubtitles, "captionSize" to captionSize,
        "captionColor" to captionColor, "captionPosition" to captionPosition,
        "captionBackground" to captionBackground, "originalVolume" to originalVolume,
        "voiceVolume" to voiceVolume, "duck" to duck, "height" to height
    ).joinToString(";") { "${it.first}=${it.second}" }

    /** Earliest step whose existing output no longer matches [new], or null if none. */
    fun firstAffectedStep(new: ProjectOptions): Step? {
        val ocrChanged = new.transcriber == Transcriber.OCR &&
            (ocrLanguage != new.ocrLanguage || ocrRegion != new.ocrRegion)
        val languageChanged = new.translator == TranslatorKind.DEVICE && sourceLanguage != new.sourceLanguage
        return when {
            transcriber != new.transcriber || ocrChanged -> Step.TRANSCRIBE
            translator != new.translator || languageChanged -> Step.TRANSLATE
            voice != new.voice || voiceSpeed != new.voiceSpeed -> Step.VOICE
            burnSubtitles != new.burnSubtitles || captionSize != new.captionSize ||
                captionColor != new.captionColor || captionPosition != new.captionPosition ||
                captionBackground != new.captionBackground || originalVolume != new.originalVolume ||
                voiceVolume != new.voiceVolume || duck != new.duck || height != new.height -> Step.EXPORT
            else -> null
        }
    }

    companion object {
        val SOURCE_LANGUAGES = listOf("en" to "Anh", "zh" to "Trung", "ja" to "Nhật", "ko" to "Hàn")
        val HEIGHTS = listOf(0, 720, 1080)

        /** Defaults for a new project that only use providers the user has actually set up. */
        fun forKeys(hasOpenAi: Boolean, hasGemini: Boolean, hasFpt: Boolean = false): ProjectOptions = ProjectOptions(
            transcriber = if (hasOpenAi) Transcriber.WHISPER else Transcriber.GEMINI,
            translator = if (hasOpenAi) TranslatorKind.OPENAI else TranslatorKind.GEMINI,
            voice = when {
                hasOpenAi -> VoiceMode.OPENAI
                hasFpt -> VoiceMode.FPT
                else -> VoiceMode.OFFLINE
            }
        )

        fun decode(text: String): ProjectOptions {
            val map = text.split(';').mapNotNull {
                val at = it.indexOf('=')
                if (at <= 0) null else it.substring(0, at) to it.substring(at + 1)
            }.toMap()
            val base = ProjectOptions()
            fun int(key: String, fallback: Int, range: IntRange) = map[key]?.toIntOrNull()?.coerceIn(range) ?: fallback
            fun choice(key: String, fallback: Int, count: Int) = map[key]?.toIntOrNull()?.takeIf { it in 0 until count } ?: fallback
            fun bool(key: String, fallback: Boolean) = map[key]?.toBooleanStrictOrNull() ?: fallback
            return ProjectOptions(
                transcriber = Transcriber.entries.firstOrNull { it.name == map["transcriber"] } ?: base.transcriber,
                ocrLanguage = choice("ocrLanguage", base.ocrLanguage, 4),
                ocrRegion = choice("ocrRegion", base.ocrRegion, 3),
                translator = TranslatorKind.entries.firstOrNull { it.name == map["translator"] } ?: base.translator,
                sourceLanguage = map["sourceLanguage"]?.takeIf { code -> SOURCE_LANGUAGES.any { it.first == code } }
                    ?: base.sourceLanguage,
                voice = VoiceMode.entries.firstOrNull { it.name == map["voice"] } ?: base.voice,
                voiceSpeed = map["voiceSpeed"]?.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(0.75f, 1.25f)
                    ?: base.voiceSpeed,
                burnSubtitles = bool("burnSubtitles", base.burnSubtitles),
                captionSize = int("captionSize", base.captionSize, 16..64),
                captionColor = choice("captionColor", base.captionColor, 3),
                captionPosition = choice("captionPosition", base.captionPosition, 3),
                captionBackground = bool("captionBackground", base.captionBackground),
                originalVolume = int("originalVolume", base.originalVolume, 0..100),
                voiceVolume = int("voiceVolume", base.voiceVolume, 0..100),
                duck = bool("duck", base.duck),
                height = map["height"]?.toIntOrNull()?.takeIf { it in HEIGHTS } ?: base.height
            )
        }
    }
}
