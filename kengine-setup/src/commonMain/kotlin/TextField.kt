package setup

/** Single-line ASCII editing for names used in Gradle, Kotlin and the ROM header. */
class TextField(initial: String) {
    var text = initial
        private set
    var cursor = text.length
        private set
    private var anchor = cursor
    val start get() = minOf(cursor, anchor)
    val end get() = maxOf(cursor, anchor)
    val selection get() = text.substring(start, end)

    fun move(to: Int, extend: Boolean = false) {
        cursor = to.coerceIn(0, text.length)
        if (!extend) anchor = cursor
    }

    fun selectAll() {
        anchor = 0
        cursor = text.length
    }

    fun insert(value: String) {
        if (value.any { it !in ' '..'~' } || text.length - (end - start) + value.length > 160) return
        val next = start + value.length
        text = text.replaceRange(start, end, value)
        move(next)
    }

    fun erase(backwards: Boolean) {
        if (start == end) move(cursor + if (backwards) -1 else 1, extend = true)
        insert("")
    }
}
