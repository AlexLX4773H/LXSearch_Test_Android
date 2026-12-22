package com.example.lxsearch.service

import com.example.lxsearch.core.MoveFromSource
import com.example.lxsearch.core.MoveToTemp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A Move To Temp scan plus which of its actions have already been carried out. */
data class MoveToTempSession(
    val scan: MoveToTemp.ScanResult,
    val moveDone: Boolean = false,
    val removeDone: Boolean = false
)

/** A Move From Source scan plus whether its move has already been carried out. */
data class MoveFromSourceSession(
    val scan: MoveFromSource.ScanResult,
    val moveDone: Boolean = false
)

/**
 * Process-wide holder for the latest scan of each scan/execute screen.
 *
 * Screens used to keep scan results in composable `remember` state, which is lost on navigation
 * while [LXJobManager.jobState] is not, leaving the screen blank on return. Keeping the session
 * here lets the screens rebuild their whole UI from this store plus the job state.
 */
object ScanSessionStore {

    private val _moveToTemp = MutableStateFlow<MoveToTempSession?>(null)
    val moveToTemp: StateFlow<MoveToTempSession?> = _moveToTemp.asStateFlow()

    private val _moveFromSource = MutableStateFlow<MoveFromSourceSession?>(null)
    val moveFromSource: StateFlow<MoveFromSourceSession?> = _moveFromSource.asStateFlow()

    fun setMoveToTempScan(scan: MoveToTemp.ScanResult) {
        _moveToTemp.value = MoveToTempSession(scan)
    }

    fun markMoveToTempDone(move: Boolean = false, remove: Boolean = false, expected: LXJob? = null) {
        val current = _moveToTemp.value ?: return
        when (expected) {
            is LXJob.MoveToTempMove -> if (expected.items != current.scan.moveItems) return
            is LXJob.MoveToTempRemove -> if (expected.folders != current.scan.emptyFolders) return
            is LXJob.MoveToTempMoveAndRemove -> if (expected.items != current.scan.moveItems ||
                expected.folders != current.scan.emptyFolders) return
            else -> Unit
        }
        _moveToTemp.value = current.copy(
            moveDone = current.moveDone || move,
            removeDone = current.removeDone || remove
        )
    }

    fun clearMoveToTemp() {
        _moveToTemp.value = null
    }

    fun setMoveFromSourceScan(scan: MoveFromSource.ScanResult) {
        _moveFromSource.value = MoveFromSourceSession(scan)
    }

    fun markMoveFromSourceDone(expected: Map<String, MoveFromSource.MoveInfo>? = null) {
        val current = _moveFromSource.value ?: return
        if (expected != null && expected != current.scan.items) return
        _moveFromSource.value = current.copy(moveDone = true)
    }

    fun clearMoveFromSource() {
        _moveFromSource.value = null
    }
}
