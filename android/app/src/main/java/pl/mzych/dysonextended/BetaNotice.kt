package pl.mzych.dysonextended

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private const val FEEDBACK_URL = "https://github.com/Macina222/dyson-extended/issues"

// Draft text: replace with your own words.
private const val BETA_TEXT =
    "Dyson Extended is a hobby project made by one person, with help from Claude (the AI). " +
        "It's still in beta, so some things may be wrong or break. Expect bugs.\n\n" +
        "Your feedback helps a lot: if something looks off or you have an idea, please tell me — " +
        "and feel free to share the app with others who have this purifier. (or maybe they don't have one, but they want to share their thoughts, I'm cooking the demo version as of now!)\n\n" +
        "If Uni and my crazy life allows me to do so, I'll expand the app to support more devices and add more features. " +
            "This app will stay free forever, maybe in the future You could be me a coffee :)\n\n" +
            "For now — Enjoy :3"


/** Shown at app start until "Don't show again" is ticked. [onClose] gets the checkbox state. */
@Composable
fun BetaNoticeDialog(onClose: (dontShowAgain: Boolean) -> Unit) {
    val uri = LocalUriHandler.current
    var dontShow by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onClose(dontShow) },
        icon = { Icon(Icons.Rounded.Science, contentDescription = null) },
        title = { Text("Beta version — Notice from Author") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(BETA_TEXT, style = MaterialTheme.typography.bodyMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .toggleable(value = dontShow, role = Role.Checkbox, onValueChange = { dontShow = it }),
                ) {
                    Checkbox(checked = dontShow, onCheckedChange = null)
                    Text("Don't show again", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onClose(dontShow) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { uri.openUri(FEEDBACK_URL) }) { Text("Send feedback") } },
    )
}
