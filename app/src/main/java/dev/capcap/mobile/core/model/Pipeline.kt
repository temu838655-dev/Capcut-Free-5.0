package dev.capcap.mobile.core.model

enum class Step(val title: String) {
    PREPARE("Chuẩn bị"),
    TRANSCRIBE("Chép lời"),
    TRANSLATE("Dịch"),
    VOICE("Lồng tiếng"),
    EXPORT("Xuất")
}

enum class StepStatus { PENDING, RUNNING, DONE, FAILED }

data class StepStates(private val values: Map<Step, StepStatus> = emptyMap()) {
    fun of(step: Step): StepStatus = values[step] ?: StepStatus.PENDING

    fun with(step: Step, status: StepStatus): StepStates =
        StepStates(if (status == StepStatus.PENDING) values - step else values + (step to status))

    fun invalidateFrom(step: Step): StepStates = StepStates(values.filterKeys { it.ordinal < step.ordinal })

    fun settleInterrupted(): StepStates = StepStates(values.filterValues { it != StepStatus.RUNNING })

    fun encode(): String = Step.entries.filter { it in values }.joinToString(";") { "${it.name}=${values.getValue(it).name}" }

    companion object {
        fun decode(text: String): StepStates {
            val values = text.split(';').mapNotNull { part ->
                val pieces = part.split('=')
                val step = Step.entries.firstOrNull { it.name == pieces.getOrNull(0) }
                val status = StepStatus.entries.firstOrNull { it.name == pieces.getOrNull(1) }
                if (step == null || status == null || status == StepStatus.PENDING) null else step to status
            }.toMap()
            return StepStates(values)
        }
    }
}

object PipelinePlan {
    fun enabled(step: Step, options: ProjectOptions): Boolean = when (step) {
        Step.TRANSLATE -> options.translator != TranslatorKind.NONE
        Step.VOICE -> options.voice != VoiceMode.NONE
        else -> true
    }

    fun stepsToRun(states: StepStates, options: ProjectOptions, target: Step): List<Step> =
        Step.entries.filter {
            it.ordinal <= target.ordinal && enabled(it, options) && states.of(it) != StepStatus.DONE
        }
}
