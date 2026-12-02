package pl.mzych.dysonextended

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

// The tabs of the app: label + icon.
enum class AppTab(val label: String, val icon: ImageVector) {
    NOW("Now", Icons.Rounded.Air),
    OUTSIDE("Outside", Icons.Rounded.Cloud),   // icon replaced by the current weather once the forecast loads
    STATE("State", Icons.Rounded.Tune),
    CHARTS("Charts", Icons.Rounded.ShowChart),
    REPORTS("Reports", Icons.Rounded.Assessment),
}

/** Empty space at the end of each tab's scrolling column: room for the floating pill + system bar. */
@Composable
fun BottomBarSpacer() {
    Spacer(Modifier.navigationBarsPadding().height(84.dp))
}

// Floating pill-shaped bar: the active tab is a filled pill with icon + label,
// the others show only their icon. Size and colour changes are animated.
@Composable
fun PillNavBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    iconFor: (AppTab) -> ImageVector = { it.icon },
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppTab.entries.forEach { tab ->
                PillNavItem(tab = tab, icon = iconFor(tab), selected = tab == selected, onClick = { onSelect(tab) })
            }
        }
    }
}

@Composable
private fun PillNavItem(tab: AppTab, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val background by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = motion.defaultEffectsSpec(),
        label = "pill background",
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = motion.defaultEffectsSpec(),
        label = "pill content",
    )
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick)
            .animateContentSize(motion.fastSpatialSpec())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Cross-fades when the icon changes (e.g. the Outside tab's weather).
        Crossfade(targetState = icon, animationSpec = motion.defaultEffectsSpec(), label = "tab icon") {
            Icon(imageVector = it, contentDescription = tab.label, tint = content)
        }
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(motion.defaultEffectsSpec()) + expandHorizontally(motion.fastSpatialSpec()),
            exit = fadeOut(motion.fastEffectsSpec()) + shrinkHorizontally(motion.fastSpatialSpec()),
        ) {
            Text(
                text = tab.label,
                color = content,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
