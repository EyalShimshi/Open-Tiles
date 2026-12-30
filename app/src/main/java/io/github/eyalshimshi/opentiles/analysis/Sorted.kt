package io.github.eyalshimshi.opentiles.analysis

/**
 * What the chart maker needs of java.util.TreeMap with Double keys, in common Kotlin (the tile
 * engine also runs in the browser, web/engine): values kept in the order of their keys, found by
 * binary search. Keys compare as Double.compareTo does, as TreeMap's natural order.
 */
internal class SortedDoubleMap<V : Any> {
    private val keys = ArrayList<Double>()
    private val items = ArrayList<V>()

    val size: Int get() = keys.size

    fun isEmpty(): Boolean = keys.isEmpty()

    /** The values in the order of their keys (a live view: copy it before changing the map). */
    val values: List<V> get() = items

    operator fun get(key: Double): V? = keys.binarySearch(key).let { if (it >= 0) items[it] else null }

    operator fun set(key: Double, value: V) {
        val at = keys.binarySearch(key)
        if (at >= 0) {
            items[at] = value
        } else {
            keys.add(-at - 1, key)
            items.add(-at - 1, value)
        }
    }

    operator fun contains(key: Double): Boolean = keys.binarySearch(key) >= 0

    fun containsKey(key: Double): Boolean = contains(key)

    fun remove(key: Double): V? {
        val at = keys.binarySearch(key)
        if (at < 0) return null
        keys.removeAt(at)
        return items.removeAt(at)
    }

    /** The value of the greatest key at most [key] (TreeMap.floorEntry). */
    fun floorValue(key: Double): V? {
        val found = keys.binarySearch(key)
        val at = if (found >= 0) found else -found - 2
        return if (at >= 0) items[at] else null
    }

    /** The value of the least key at least [key] (TreeMap.ceilingEntry). */
    fun ceilingValue(key: Double): V? {
        val found = keys.binarySearch(key)
        val at = if (found >= 0) found else -found - 1
        return if (at < keys.size) items[at] else null
    }

    /** The values of the keys from [from] to [to], both included (TreeMap.subMap(from, true, to, true).values). */
    fun valuesBetween(from: Double, to: Double): List<V> {
        if (to < from) return emptyList()
        val low = keys.binarySearch(from).let { if (it >= 0) it else -it - 1 }
        var high = keys.binarySearch(to).let { if (it >= 0) it + 1 else -it - 1 }
        if (high < low) high = low
        return items.subList(low, high).toList()
    }
}

/** What the chart maker needs of java.util.TreeSet with Double values, in common Kotlin. */
internal class SortedDoubleSet {
    private val keys = ArrayList<Double>()

    fun add(key: Double): Boolean {
        val at = keys.binarySearch(key)
        if (at >= 0) return false
        keys.add(-at - 1, key)
        return true
    }

    /** The greatest value at most [key], or null. */
    fun floor(key: Double): Double? {
        val found = keys.binarySearch(key)
        val at = if (found >= 0) found else -found - 2
        return if (at >= 0) keys[at] else null
    }

    /** The least value at least [key], or null. */
    fun ceiling(key: Double): Double? {
        val found = keys.binarySearch(key)
        val at = if (found >= 0) found else -found - 1
        return if (at < keys.size) keys[at] else null
    }
}