package at.quickme.takt

import kotlinx.coroutines.flow.StateFlow

interface Actions {
    val book: StateFlow<Book>
    fun add(title: String, finish: String, kind: Kind, minutes: Int, tomorrow: Boolean)
    fun save(todo: Todo)
    fun complete(todo: Todo)
    fun defer(todo: Todo)
    fun start(slot: Slot)
    fun stop()
    fun pause(minutes: Int)
    fun save(compass: Compass)
    fun review(review: Review)
    fun habit(title: String)
    fun connect(code: String)
    fun pairing(): String
    fun permissions()
    fun stress(value: Boolean)
}

interface WebActions : Actions {
    fun disconnect()
}
