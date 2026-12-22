package com.example.lxsearch

import androidx.navigation3.runtime.NavKey
import com.example.lxsearch.service.FileListVersion
import kotlinx.serialization.Serializable

@Serializable data object Main : NavKey
@Serializable data class CreateFileListRoute(val initialVersion: FileListVersion? = null) : NavKey
@Serializable data object SearchRoute : NavKey
@Serializable data object NameCircleRoute : NavKey
@Serializable data object MoveToTempRoute : NavKey
@Serializable data object MoveFromSourceRoute : NavKey
@Serializable data class InputFilesRoute(val initialFileName: String? = null) : NavKey
@Serializable data object SearchViewRoute : NavKey
@Serializable data class FolderBrowserRoute(val path: String) : NavKey
@Serializable data class ReaderRoute(val sourcePath: String, val startEntry: String? = null) : NavKey
@Serializable data object TrashRoute : NavKey
@Serializable data object ReportsRoute : NavKey
@Serializable data class ReportViewerRoute(val fileName: String) : NavKey

@Serializable data object JobsRoute : NavKey
