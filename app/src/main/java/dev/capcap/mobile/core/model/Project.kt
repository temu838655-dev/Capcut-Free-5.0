package dev.capcap.mobile.core.model

data class Project(
    val id: Long,
    val name: String,
    val videoUri: String,
    val durationMs: Long,
    val options: ProjectOptions,
    val states: StepStates,
    val error: String,
    val voiceProfiles: String,
    val source: List<Cue>,
    val translated: List<Cue>,
    val updatedAt: Long
) {
    /** Cues used for preview, voice and export. */
    val activeCues: List<Cue> get() = translated.ifEmpty { source }
}

data class ProjectSummary(
    val id: Long,
    val name: String,
    val videoUri: String,
    val durationMs: Long,
    val cueCount: Int,
    val options: ProjectOptions,
    val states: StepStates,
    val updatedAt: Long
)
