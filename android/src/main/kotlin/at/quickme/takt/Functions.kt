package at.quickme.takt

import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint

@RequiresApi(36)
@AppFunctionServiceEntryPoint(serviceName = "TaktAppFunctionService", appFunctionXmlFileName = "takt_app_functions")
abstract class Functions : AppFunctionService() {
    private val store get() = (application as TaktApplication).store

    /**
     * Read today's or tomorrow's planned steps in Takt. Each line contains its task ID, time and title.
     * @param tomorrow True for tomorrow. Leave out for today.
     * @return Scheduled tasks and their IDs, or a note when the plan is empty.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getDay(tomorrow: Boolean? = null): String {
        store.tick()
        val b = store.book.value
        return buildList {
            if (tomorrow != true) b.focus?.todo?.let { add("${it.id} · Fokus · ${it.title}") }
            b.plan(tomorrow == true).forEach { add("${it.todo.id} · ${it.time} · ${it.todo.title}") }
        }.joinToString("\n").ifBlank { "Keine Schritte eingeplant." }
    }

    /**
     * Add a task to the owner's Takt inbox. This does not change external calendar events.
     * @param title Short task title.
     * @param minutes Estimated duration from 1 to 90 minutes.
     * @param finish What counts as finished.
     * @param tomorrow True to wait until tomorrow.
     * @return Acknowledgement or input error.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun addTask(title: String, minutes: Long? = null, finish: String? = null, tomorrow: Boolean? = null): String {
        val duration = minutes ?: 15L
        if (title.isBlank() || title.length > 160 || duration !in 1L..90L || finish.orEmpty().length > 300)
            return "Titel oder Zeit ungültig."
        store.add(title, finish.orEmpty(), Kind.MUST, duration.toInt(), tomorrow == true)
        return "Aufgabe gespeichert."
    }

    /**
     * Mark one planned task complete, only when the owner explicitly requests this.
     * @param taskId Exact ID returned by getDay for today.
     * @return Whether the requested task was found and completed.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun completeTask(taskId: String): String {
        val b = store.book.value
        val task = (b.plan().map { it.todo } + listOfNotNull(b.focus?.todo)).find { it.id == taskId }
            ?: return "Dieser Schritt steht heute nicht im Plan."
        store.complete(task)
        return "Erledigt."
    }
}
