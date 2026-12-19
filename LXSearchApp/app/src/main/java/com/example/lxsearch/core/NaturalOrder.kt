package com.example.lxsearch.core

/**
 * Compares strings the way people read them: runs of digits compare by numeric value, so
 * "page 2" < "page 10" and "1, 2, 10" sorts the same as "01, 02, 10".
 *
 * Text runs compare case-insensitively. When two names are otherwise equal ("01" vs "1"), the one
 * with fewer leading zeros sorts first, then a case-sensitive comparison keeps the order total.
 */
object NaturalOrderComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        var zeroTieBreak = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val startA = i
                val startB = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val numA = a.substring(startA, i).trimStart('0')
                val numB = b.substring(startB, j).trimStart('0')
                // Longer (zero-stripped) digit run is the bigger number; same length compares digit by digit.
                if (numA.length != numB.length) return numA.length - numB.length
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp
                if (zeroTieBreak == 0) zeroTieBreak = (i - startA) - (j - startB)
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }
        val remaining = (a.length - i) - (b.length - j)
        if (remaining != 0) return remaining
        if (zeroTieBreak != 0) return zeroTieBreak
        return a.compareTo(b)
    }
}
