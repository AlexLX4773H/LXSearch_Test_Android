package com.example.lxsearch

import androidx.navigation3.runtime.NavKey
import java.io.File

/**
 * Opens [path] in the folder browser. If one of the folder screens right below the current one
 * (the run of them, stopping at any other screen) already shows that folder, goes back to it
 * instead, keeping its scroll position, so stepping up doesn't pile up copies.
 */
fun MutableList<NavKey>.goToFolder(path: String) {
    val target = File(path)
    var index = lastIndex - 1
    while (index >= 0) {
        val route = this[index] as? FolderBrowserRoute ?: break
        if (File(route.path) == target) {
            // removeAt(lastIndex), not removeLast(): the latter is missing on older Android versions.
            while (lastIndex > index) removeAt(lastIndex)
            return
        }
        index--
    }
    add(FolderBrowserRoute(path))
}
