package com.swordfish.lemuroid.app.mobile.feature.walker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import io.github.lemuroid.plugins.GameLink

class WalkerActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val link = GameLink.from(this) ?: return finish()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { WalkerDialog(link) { finish() } }
        }
    }
}
