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

    @Test fun noKeysPointsToTheFreeGeminiAndOnDeviceVoice() {
        val options = ProjectOptions.forKeys(hasOpenAi = false, hasGemini = false)
        assertEquals(TranslatorKind.GEMINI, options.translator)
        assertEquals(Transcriber.GEMINI, options.transcriber)
        assertEquals(VoiceMode.OFFLINE, options.voice)
    }

    @Test fun transcriptionFollowsTheKeysAndPrefersFree() {
        assertEquals(Transcriber.WHISPER, ProjectOptions.forKeys(hasOpenAi = true, hasGemini = true).transcriber)
        assertEquals(Transcriber.WHISPER, ProjectOptions.forKeys(hasOpenAi = true, hasGemini = false).transcriber)
        assertEquals(Transcriber.GEMINI, ProjectOptions.forKeys(hasOpenAi = false, hasGemini = true).transcriber)
    }

    @Test fun geminiTranscriberSurvivesSavingAndLoading() {
        val saved = ProjectOptions(transcriber = Transcriber.GEMINI).encode()
        assertEquals(Transcriber.GEMINI, ProjectOptions.decode(saved).transcriber)
        assertEquals(Transcriber.WHISPER, ProjectOptions.decode(ProjectOptions(transcriber = Transcriber.WHISPER).encode()).transcriber)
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
