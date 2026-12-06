package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultOptionsTest {
    @Test fun openAiKeyKeepsOpenAiTranslateAndVoice() {
        val options = ProjectOptions.forKeys(hasOpenAi = true, hasGemini = true)
        assertEquals(TranslatorKind.OPENAI, options.translator)
        assertEquals(VoiceMode.OPENAI, options.voice)
    }

    @Test fun geminiOnlyTranslatesWithGeminiAndReadsWithAndroidVoice() {
        val options = ProjectOptions.forKeys(hasOpenAi = false, hasGemini = true)
        assertEquals(TranslatorKind.GEMINI, options.translator)
        assertEquals(VoiceMode.OFFLINE, options.voice)
    }

    @Test fun noKeysFallsBackToFreeOnDeviceVoiceButKeepsDefaultTranslator() {
        val options = ProjectOptions.forKeys(hasOpenAi = false, hasGemini = false)
        assertEquals(TranslatorKind.OPENAI, options.translator)
        assertEquals(VoiceMode.OFFLINE, options.voice)
    }

    @Test fun otherOptionsStayAtTheirDefaults() {
        val options = ProjectOptions.forKeys(hasOpenAi = false, hasGemini = true)
        assertEquals(ProjectOptions().copy(translator = TranslatorKind.GEMINI, voice = VoiceMode.OFFLINE), options)
    }

    @Test fun fptKeyWithoutOpenAiUsesTheFreeRegionalVoices() {
        val options = ProjectOptions.forKeys(hasOpenAi = false, hasGemini = true, hasFpt = true)
        assertEquals(TranslatorKind.GEMINI, options.translator)
        assertEquals(VoiceMode.FPT, options.voice)
    }

    @Test fun openAiKeyStillWinsOverFptKey() {
        val options = ProjectOptions.forKeys(hasOpenAi = true, hasGemini = false, hasFpt = true)
        assertEquals(VoiceMode.OPENAI, options.voice)
    }

    @Test fun fptVoiceModeSurvivesSavingAndLoading() {
        val saved = ProjectOptions(voice = VoiceMode.FPT).encode()
        assertEquals(VoiceMode.FPT, ProjectOptions.decode(saved).voice)
    }
}
