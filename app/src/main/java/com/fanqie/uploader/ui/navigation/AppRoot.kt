package com.fanqie.uploader.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.fanqie.uploader.data.repository.NovelRepository
import com.fanqie.uploader.ui.screens.ChaptersScreen
import com.fanqie.uploader.ui.screens.HistoryScreen
import com.fanqie.uploader.ui.screens.HomeScreen
import com.fanqie.uploader.ui.screens.ImportScreen
import com.fanqie.uploader.ui.screens.LogsScreen
import com.fanqie.uploader.ui.screens.SettingsScreen
import com.fanqie.uploader.ui.screens.TutorialScreen
import com.fanqie.uploader.ui.screens.UploadScreen
import com.fanqie.uploader.upload.UploadController

enum class AppRoute(
    val title: String,
    val icon: ImageVector? = null,
    val isTopLevel: Boolean = false
) {
    HOME("首页", Icons.Outlined.Home, true),
    IMPORT("导入", Icons.Outlined.FileUpload, true),
    CHAPTERS("章节", Icons.Outlined.AutoStories, true),
    UPLOAD("上传", Icons.Outlined.CloudUpload, true),
    SETTINGS("设置", Icons.Outlined.Settings, true),
    HISTORY("历史记录"),
    LOGS("运行日志"),
    TUTORIAL("使用教程")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    repository: NovelRepository,
    uploadController: UploadController
) {
    var currentRoute by remember { mutableStateOf(AppRoute.HOME) }
    val topLevelTabs = remember {
        listOf(
            AppRoute.HOME,
            AppRoute.IMPORT,
            AppRoute.CHAPTERS,
            AppRoute.UPLOAD,
            AppRoute.SETTINGS
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!currentRoute.isTopLevel) {
                TopAppBar(
                    title = { Text(currentRoute.title) },
                    navigationIcon = {
                        IconButton(onClick = { currentRoute = AppRoute.HOME }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        bottomBar = {
            if (currentRoute.isTopLevel) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    topLevelTabs.forEach { route ->
                        NavigationBarItem(
                            selected = currentRoute == route,
                            onClick = { currentRoute = route },
                            icon = {
                                route.icon?.let { Icon(imageVector = it, contentDescription = route.title) }
                            },
                            label = { Text(route.title) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentRoute) {
                AppRoute.HOME -> HomeScreen(
                    repository = repository,
                    onNavigateImport = { currentRoute = AppRoute.IMPORT },
                    onNavigateChapters = { currentRoute = AppRoute.CHAPTERS },
                    onNavigateUpload = { currentRoute = AppRoute.UPLOAD },
                    onNavigateHistory = { currentRoute = AppRoute.HISTORY },
                    onNavigateLogs = { currentRoute = AppRoute.LOGS },
                    onNavigateSettings = { currentRoute = AppRoute.SETTINGS },
                    onNavigateTutorial = { currentRoute = AppRoute.TUTORIAL }
                )
                AppRoute.IMPORT -> ImportScreen(
                    repository = repository,
                    onImportSuccess = { currentRoute = AppRoute.CHAPTERS }
                )
                AppRoute.CHAPTERS -> ChaptersScreen(
                    repository = repository,
                    onNavigateUpload = { currentRoute = AppRoute.UPLOAD }
                )
                AppRoute.UPLOAD -> UploadScreen(
                    repository = repository,
                    uploadController = uploadController
                )
                AppRoute.SETTINGS -> SettingsScreen(
                    repository = repository,
                    onNavigateTutorial = { currentRoute = AppRoute.TUTORIAL }
                )
                AppRoute.HISTORY -> HistoryScreen(repository = repository)
                AppRoute.LOGS -> LogsScreen(repository = repository)
                AppRoute.TUTORIAL -> TutorialScreen()
            }
        }
    }
}
