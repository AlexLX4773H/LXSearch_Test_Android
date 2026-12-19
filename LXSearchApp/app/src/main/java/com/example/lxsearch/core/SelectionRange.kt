package com.example.lxsearch.core

/**
 * Extends a multi-selection to a contiguous range: [selected] plus every key between the first and
 * last selected item in [orderedKeys]. Selected keys missing from [orderedKeys] are kept but don't
 * bound the range. With fewer than two selected items in the list, [selected] is returned unchanged.
 */
fun selectRange(orderedKeys: List<String>, selected: Set<String>): Set<String> {
    val first = orderedKeys.indexOfFirst { it in selected }
    val last = orderedKeys.indexOfLast { it in selected }
    if (first < 0 || first == last) return selected
    return selected + orderedKeys.subList(first, last + 1)
}
