package dev.capcap.mobile.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectBadgeTest {
    private val all = ProjectOptions()

    private fun states(vararg pairs: Pair<Step, StepStatus>): StepStates =
        pairs.fold(StepStates()) { acc, (step, status) -> acc.with(step, status) }

    @Test fun untouchedProjectIsNew() {
        assertEquals(ProjectBadge.NEW, ProjectBadge.of(StepStates(), all))
    }

    @Test fun finishedStepsWithoutExportMeanWorkInProgress() {
        val done = states(Step.PREPARE to StepStatus.DONE, Step.TRANSCRIBE to StepStatus.DONE)
        assertEquals(ProjectBadge.PROGRESS, ProjectBadge.of(done, all))
    }

    @Test fun exportedVideoIsMarkedExported() {
        val done = Step.entries.fold(StepStates()) { acc, step -> acc.with(step, StepStatus.DONE) }
        assertEquals(ProjectBadge.EXPORTED, ProjectBadge.of(done, all))
    }

    @Test fun runningStepShowsProcessing() {
        val running = states(Step.PREPARE to StepStatus.DONE, Step.TRANSCRIBE to StepStatus.RUNNING)
        assertEquals(ProjectBadge.RUNNING, ProjectBadge.of(running, all))
    }

    @Test fun failureWinsOverEverythingElse() {
        val mixed = states(
            Step.PREPARE to StepStatus.DONE, Step.TRANSCRIBE to StepStatus.RUNNING, Step.TRANSLATE to StepStatus.FAILED,
            Step.EXPORT to StepStatus.DONE
        )
        assertEquals(ProjectBadge.FAILED, ProjectBadge.of(mixed, all))
    }

    @Test fun stepsThatAreTurnedOffAreIgnored() {
        val options = ProjectOptions(translator = TranslatorKind.NONE, voice = VoiceMode.NONE)
        val stale = states(Step.TRANSLATE to StepStatus.FAILED, Step.VOICE to StepStatus.RUNNING)
        assertEquals(ProjectBadge.NEW, ProjectBadge.of(stale, options))
    }

    @Test fun everyBadgeHasAShortLabel() {
        ProjectBadge.entries.forEach { assertEquals(it.label, it.label.trim().ifEmpty { "x" }) }
        assertEquals(ProjectBadge.entries.size, ProjectBadge.entries.map { it.label }.toSet().size)
    }
}
