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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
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
import pl.mzych.dysonextended.ui.theme.DysonExtendedTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DysonExtendedTheme {
                DysonApp()
            }
        }
    }
}

@Composable
fun DysonApp() {
    // Which tab is open. "rememberSaveable" keeps it when the screen rotates.
    var currentTab by rememberSaveable { mutableStateOf(AppTab.NOW) }
    val motion = MaterialTheme.motionScheme

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                PillNavBar(selected = currentTab, onSelect = { currentTab = it })
            }
        },
    ) { innerPadding ->
        // Cross-fade between the screens when the tab changes.
        AnimatedContent(
            targetState = currentTab,
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "tab content",
            modifier = Modifier.padding(innerPadding),
        ) { tab ->
            when (tab) {
                AppTab.NOW -> Greeting(name = "Dyson Extended")
                AppTab.CHARTS -> PlaceholderScreen("Charts", "Air quality charts will live here.")
                AppTab.REPORTS -> PlaceholderScreen("Reports", "Weekly and monthly reports will live here.")
                AppTab.SETTINGS -> PlaceholderScreen("Settings", "App settings will live here.")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(16.dp)) {
        Text(
            text = "Welcome to $name!",
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = "Your air purifier at a glance",
            style = MaterialTheme.typography.bodyLarge
        )
        LoadingIndicator()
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
