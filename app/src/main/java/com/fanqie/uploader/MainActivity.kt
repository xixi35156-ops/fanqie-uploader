package com.fanqie.uploader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.fanqie.uploader.data.model.DarkModeSetting
import com.fanqie.uploader.ui.navigation.AppRoot
import com.fanqie.uploader.ui.theme.FanqieUploaderTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as FanqieUploaderApp
        setContent {
            val settings by app.repository.settings.collectAsState()
            val darkTheme = when (settings.darkMode) {
                DarkModeSetting.SYSTEM -> isSystemInDarkTheme()
                DarkModeSetting.LIGHT -> false
                DarkModeSetting.DARK -> true
            }
            FanqieUploaderTheme(darkTheme = darkTheme) {
                AppRoot(
                    repository = app.repository,
                    uploadController = app.uploadController
                )
            }
        }
    }
}
