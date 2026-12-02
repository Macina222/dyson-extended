package pl.mzych.dysonextended

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.ThemeMode
import pl.mzych.dysonextended.ui.theme.DysonExtendedTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettings.init(applicationContext)   // load saved settings before the first screen draws
        setContent {
            val dark = when (AppSettings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status / navigation bar icons must match the app's theme, not the phone's.
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            DysonExtendedTheme(darkTheme = dark) {
                DysonApp()
            }
        }
    }
}

@Composable
fun DysonApp() {
    // Which tab is open. "rememberSaveable" keeps it when the screen rotates.
    var currentTab by rememberSaveable { mutableStateOf(AppTab.NOW) }
    // Settings is a full page opened from the top-right button, not a tab.
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme
    // Now-screen data lives here, so it is kept (and refreshed) while other tabs are open.
    val nowModel = rememberNowModel()
    // Outdoor data for the Tips tab, also kept across tab switches.
    val tipsModel = rememberTipsModel()

    // The system back gesture closes Settings instead of leaving the app.
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    AnimatedContent(
        targetState = settingsOpen,
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        },
        label = "settings page",
    ) { showSettings ->
        if (showSettings) {
            SettingsScreen(nowModel = nowModel, onBack = { settingsOpen = false })
        } else {
            MainTabs(
                currentTab = currentTab,
                onSelectTab = { currentTab = it },
                onOpenSettings = { settingsOpen = true },
                nowModel = nowModel,
                tipsModel = tipsModel,
            )
        }
    }
}

/** Tabs + floating pill bar, with the settings button in the top-right corner of every tab. */
@Composable
private fun MainTabs(
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onOpenSettings: () -> Unit,
    nowModel: NowModel,
    tipsModel: TipsModel,
) {
    val motion = MaterialTheme.motionScheme
    // The pill floats over the content (no bar slot with its own background): screens scroll
    // underneath it and end with BottomBarSpacer() so their last card can be scrolled above it.
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding())) {
            // Cross-fade between the screens when the tab changes.
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                },
                label = "tab content",
            ) { tab ->
                when (tab) {
                    AppTab.NOW -> NowScreen(nowModel)
                    AppTab.TIPS -> TipsScreen(tipsModel, nowModel)
                    AppTab.STATE -> StateScreen(nowModel)
                    AppTab.CHARTS -> ChartsScreen()
                    AppTab.REPORTS -> ReportsScreen(nowModel)
                }
            }
            // Like the account picture in Google apps: always in the top-right corner, on every tab.
            FilledTonalIconButton(
                onClick = onOpenSettings,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 12.dp),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
            }
            PillNavBar(
                selected = currentTab,
                onSelect = onSelectTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            )
        }
    }
}

// Simple screen with a title and one line of text, used until the real screens exist.
@Composable
fun PlaceholderScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(16.dp)) {
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
        Text(text = description, style = MaterialTheme.typography.bodyLarge)
    }
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    DysonExtendedTheme {
        DysonApp()
    }
}
