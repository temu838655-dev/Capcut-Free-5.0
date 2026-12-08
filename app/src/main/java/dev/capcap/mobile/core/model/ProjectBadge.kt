package dev.capcap.mobile.core.model

/** One-word state of a project shown on its tile in the project list. */
enum class ProjectBadge(val label: String) {
    NEW("Mới"),
    PROGRESS("Đang làm"),
    RUNNING("Đang xử lý"),
    FAILED("Lỗi"),
    EXPORTED("Đã xuất");

    companion object {
        /** Steps the project has turned off never count, even if a stale status is stored for them. */
        fun of(states: StepStates, options: ProjectOptions): ProjectBadge {
            val steps = Step.entries.filter { PipelinePlan.enabled(it, options) }
            return when {
                steps.any { states.of(it) == StepStatus.FAILED } -> FAILED
                steps.any { states.of(it) == StepStatus.RUNNING } -> RUNNING
                states.of(Step.EXPORT) == StepStatus.DONE -> EXPORTED
                steps.any { states.of(it) == StepStatus.DONE } -> PROGRESS
                else -> NEW
            }
        }
    }
}
