package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PipelineTest {
    private val all = ProjectOptions()

    @Test fun runAllSkipsDoneStepsAndKeepsOrder() {
        val states = StepStates().with(Step.PREPARE, StepStatus.DONE).with(Step.TRANSCRIBE, StepStatus.DONE)
        assertEquals(listOf(Step.TRANSLATE, Step.VOICE, Step.EXPORT), PipelinePlan.stepsToRun(states, all, Step.EXPORT))
    }

    @Test fun singleStepIncludesMissingPrerequisites() {
        assertEquals(listOf(Step.PREPARE, Step.TRANSCRIBE, Step.TRANSLATE), PipelinePlan.stepsToRun(StepStates(), all, Step.TRANSLATE))
    }

    @Test fun disabledStepsAreNeverPlanned() {
        val options = ProjectOptions(translator = TranslatorKind.NONE, voice = VoiceMode.NONE)
        assertEquals(listOf(Step.PREPARE, Step.TRANSCRIBE, Step.EXPORT), PipelinePlan.stepsToRun(StepStates(), options, Step.EXPORT))
    }

    @Test fun invalidateResetsThatStepAndLaterOnes() {
        var states = StepStates()
        Step.entries.forEach { states = states.with(it, StepStatus.DONE) }
        val result = states.invalidateFrom(Step.TRANSLATE)
        assertEquals(StepStatus.DONE, result.of(Step.TRANSCRIBE))
        assertEquals(StepStatus.PENDING, result.of(Step.TRANSLATE))
        assertEquals(StepStatus.PENDING, result.of(Step.EXPORT))
    }

    @Test fun interruptedStepsBecomePendingAgain() {
        val states = StepStates().with(Step.PREPARE, StepStatus.DONE).with(Step.TRANSCRIBE, StepStatus.RUNNING)
        assertEquals(StepStatus.PENDING, states.settleInterrupted().of(Step.TRANSCRIBE))
        assertEquals(StepStatus.DONE, states.settleInterrupted().of(Step.PREPARE))
    }

    @Test fun statesSurviveEncodingAndTolerateGarbage() {
        val states = StepStates().with(Step.VOICE, StepStatus.FAILED).with(Step.PREPARE, StepStatus.DONE)
        assertEquals(states, StepStates.decode(states.encode()))
        assertEquals(StepStates(), StepStates.decode("nonsense=1;;VOICE=what"))
    }

    @Test fun optionsSurviveEncoding() {
        val options = ProjectOptions(
            transcriber = Transcriber.OCR, ocrLanguage = 2, ocrRegion = 1,
            translator = TranslatorKind.DEVICE, sourceLanguage = "ja", voice = VoiceMode.OFFLINE,
            voiceSpeed = 1.15f, burnSubtitles = false, captionSize = 40, captionColor = 2,
            captionPosition = 1, captionBackground = false, originalVolume = 0, voiceVolume = 80,
            duck = true, height = 720
        )
        assertEquals(options, ProjectOptions.decode(options.encode()))
    }

    @Test fun damagedOptionsFallBackToSafeValues() {
        val decoded = ProjectOptions.decode("voiceSpeed=99;height=123;translator=??;originalVolume=-5;sourceLanguage=;captionColor=9")
        assertEquals(1.25f, decoded.voiceSpeed)
        assertEquals(0, decoded.height)
        assertEquals(TranslatorKind.OPENAI, decoded.translator)
        assertEquals(0, decoded.originalVolume)
        assertEquals("en", decoded.sourceLanguage)
        assertEquals(0, decoded.captionColor)
    }

    @Test fun changedOptionsInvalidateFromTheEarliestAffectedStep() {
        assertNull(all.firstAffectedStep(all))
        assertEquals(Step.TRANSCRIBE, all.firstAffectedStep(all.copy(transcriber = Transcriber.OCR, height = 720)))
        assertEquals(Step.TRANSLATE, all.firstAffectedStep(all.copy(translator = TranslatorKind.GEMINI)))
        assertEquals(Step.VOICE, all.firstAffectedStep(all.copy(voiceSpeed = 1.1f)))
        assertEquals(Step.EXPORT, all.firstAffectedStep(all.copy(captionSize = 20)))
    }

    @Test fun ocrOnlySettingsDoNotInvalidateWhisperTranscripts() {
        assertNull(all.firstAffectedStep(all.copy(ocrLanguage = 3)))
    }
}
