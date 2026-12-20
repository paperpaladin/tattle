// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

/** A fixed-capacity buffer that drops its oldest element when full. Not thread-safe: the caller locks. */
internal class RingBuffer<T>(private val capacity: Int) {
    init { require(capacity > 0) { "capacity must be positive" } }

    private val items = ArrayList<Any?>(capacity)
    private var start = 0

    val size: Int get() = items.size

    fun append(item: T) {
        if (items.size < capacity) {
            items.add(item)
        } else {
            items[start] = item
            start = (start + 1) % capacity
        }
    }

    fun clear() {
        items.clear()
        start = 0
    }

    /** The elements from oldest to newest, as a copy. */
    @Suppress("UNCHECKED_CAST")
    fun snapshot(): List<T> = List(items.size) { items[(start + it) % items.size] as T }
}
