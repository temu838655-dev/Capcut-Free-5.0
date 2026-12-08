package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolStatusTest {
    private val all = ProjectOptions()

    @Test fun pendingStepHasNoMark() {
        assertEquals(ToolStatus.NONE, ToolStatus.of(Step.TRANSCRIBE, StepStates(), all))
    }

    @Test fun stepStatusIsCarriedOver() {
        val states = StepStates()
            .with(Step.PREPARE, StepStatus.DONE)
            .with(Step.TRANSCRIBE, StepStatus.RUNNING)
            .with(Step.TRANSLATE, StepStatus.FAILED)
        assertEquals(ToolStatus.DONE, ToolStatus.of(Step.PREPARE, states, all))
        assertEquals(ToolStatus.RUNNING, ToolStatus.of(Step.TRANSCRIBE, states, all))
        assertEquals(ToolStatus.FAILED, ToolStatus.of(Step.TRANSLATE, states, all))
    }

    @Test fun turnedOffStepIsOffWhateverIsStoredForIt() {
        val options = ProjectOptions(translator = TranslatorKind.NONE, voice = VoiceMode.NONE)
        val stale = StepStates().with(Step.TRANSLATE, StepStatus.FAILED).with(Step.VOICE, StepStatus.DONE)
        assertEquals(ToolStatus.OFF, ToolStatus.of(Step.TRANSLATE, stale, options))
        assertEquals(ToolStatus.OFF, ToolStatus.of(Step.VOICE, stale, options))
        assertEquals(ToolStatus.NONE, ToolStatus.of(Step.EXPORT, stale, options))
    }
}
