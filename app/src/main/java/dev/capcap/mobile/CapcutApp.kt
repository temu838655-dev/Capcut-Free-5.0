package dev.capcap.mobile

import android.app.Application
import androidx.room.Room
import dev.capcap.mobile.core.data.ProjectDatabase
import dev.capcap.mobile.core.data.ProjectRepository
import dev.capcap.mobile.core.data.SettingsStore
import dev.capcap.mobile.core.work.PipelineController
import dev.capcap.mobile.engine.StepRunner

/** Composition root: one instance of each service for the whole process. */
class AppGraph(app: Application) {
    private val database = Room.databaseBuilder(app, ProjectDatabase::class.java, "projects.db").build()
    val projects = ProjectRepository(app, database.projects())
    val settings = SettingsStore(app)
    val steps = StepRunner(app, projects, settings)
    val pipeline by lazy { PipelineController(app) }
}

class CapcutApp : Application() {
    val graph by lazy { AppGraph(this) }
}
