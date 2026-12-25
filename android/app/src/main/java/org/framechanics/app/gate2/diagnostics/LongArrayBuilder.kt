package org.framechanics.app.gate2.diagnostics

class LongArrayBuilder(initialCapacity: Int = 1_024) {
    private var values = LongArray(initialCapacity.coerceAtLeast(1))
    private var size = 0

    fun add(value: Long) {
        if (size == values.size) values = values.copyOf(values.size * 2)
        values[size++] = value
    }

    fun toArray(): LongArray = values.copyOf(size)
}
