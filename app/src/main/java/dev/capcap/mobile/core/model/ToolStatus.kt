package dev.capcap.mobile.core.model

/** The small mark shown on an editor tool that stands for a pipeline step. */
enum class ToolStatus {
    NONE, DONE, RUNNING, FAILED, OFF;

    companion object {
        fun of(step: Step, states: StepStates, options: ProjectOptions): ToolStatus {
            if (!PipelinePlan.enabled(step, options)) return OFF
            return when (states.of(step)) {
                StepStatus.PENDING -> NONE
                StepStatus.RUNNING -> RUNNING
                StepStatus.DONE -> DONE
                StepStatus.FAILED -> FAILED
            }
        }
    }
}
