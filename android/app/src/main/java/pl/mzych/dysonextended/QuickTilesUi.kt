package pl.mzych.dysonextended

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.mzych.dysonextended.data.AppSettings
import pl.mzych.dysonextended.data.MAX_QUICK_TILES
import pl.mzych.dysonextended.data.QuickTile
import pl.mzych.dysonextended.data.REPORT_ZONE
import pl.mzych.dysonextended.data.TileContent
import pl.mzych.dysonextended.data.TileInputs
import pl.mzych.dysonextended.data.TileTarget
import pl.mzych.dysonextended.data.buildOutlook
import pl.mzych.dysonextended.data.move
import pl.mzych.dysonextended.data.tileContent
import pl.mzych.dysonextended.data.toggle
import pl.mzych.dysonextended.data.upcomingHours
import java.time.LocalDateTime

internal fun quickTileIcon(tile: QuickTile): ImageVector = when (tile) {
    QuickTile.WATER -> Icons.Rounded.WaterDrop
    QuickTile.FILTER -> Icons.Rounded.FilterAlt
    QuickTile.DEEP_CLEAN -> Icons.Rounded.CleaningServices
    QuickTile.OUTSIDE -> Icons.Rounded.Cloud
    QuickTile.AIRING -> Icons.Rounded.Window
    QuickTile.TODAY -> Icons.Rounded.Verified
    QuickTile.ABOVE -> Icons.Rounded.Timer
    QuickTile.FAN -> Icons.Rounded.Air
    QuickTile.HUMIDIFIER -> Icons.Rounded.Opacity
    QuickTile.BATTERY -> Icons.Rounded.BatteryChargingFull
}

/** Everything the tiles read, from the models that already hold it. The outlook is built like on Outside. */
@Composable
internal fun rememberTileInputs(now: NowModel, tips: TipsModel): TileInputs {
    val indoorPm = now.data?.pollutants?.firstOrNull { it.key == "pm25" }?.value
    val limit = AppSettings.thresholds["pm25"] ?: 15.0
    val thisHour = LocalDateTime.now(REPORT_ZONE).withMinute(0).withSecond(0).withNano(0)
    val fc = remember(tips.forecast, thisHour) { upcomingHours(tips.forecast, thisHour) }
    val outlook = remember(fc, tips.outdoor, indoorPm, limit) { buildOutlook(fc, tips.outdoor, indoorPm, 7.0..12.0, limit) }
    return TileInputs(now.data, now.maintenance, tips.outdoor, outlook, now.today)
}

/** One tile: icon, big value, short caption. Alert → error colours; Outside tints its icon in the IJP colour. */
@Composable
internal fun QuickTileCard(tile: QuickTile, content: TileContent, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val container = if (content.alert) scheme.errorContainer else scheme.surfaceContainerHigh
    val onContainer = if (content.alert) scheme.onErrorContainer else scheme.onSurface
    val iconTint = when {
        content.alert -> scheme.onErrorContainer
        content.colorHex != null -> hexColor(content.colorHex)
        else -> scheme.primary
    }
    Card(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(quickTileIcon(tile), contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            Text(
                content.value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                content.caption,
                style = MaterialTheme.typography.labelMedium,
                color = if (content.alert) onContainer else scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The chosen tiles side by side, equal widths and heights. [onOpen] == null → not clickable (editor preview). */
@Composable
internal fun QuickTilesRow(tiles: List<QuickTile>, inputs: TileInputs, onOpen: ((TileTarget) -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.forEach { tile ->
            val c = tileContent(tile, inputs)
            QuickTileCard(
                tile, c,
                onClick = onOpen?.let { open -> { open(c.target) } },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

/** Dashed card shown when no tile is chosen. */
@Composable
internal fun QuickTilesPlaceholder(onClick: (() -> Unit)?) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    color = outline,
                    cornerRadius = CornerRadius(24.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx()))),
                )
            }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 20.dp),
    ) {
        Text("Press ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.Rounded.Edit, contentDescription = "pencil", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(" to customize your Quick Tiles", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The Quick Tiles part of Now: title + ✎, then the chosen tiles (or the dashed hint when none).
 * Nothing at all when hidden in Settings.
 */
@Composable
fun QuickTilesSection(inputs: TileInputs, onEdit: () -> Unit, onOpen: (TileTarget) -> Unit) {
    if (!AppSettings.quickTilesVisible) return
    val chosen = AppSettings.quickTiles
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle("Quick tiles") }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit Quick Tiles", tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (chosen.isEmpty()) QuickTilesPlaceholder(onClick = onEdit) else QuickTilesRow(chosen, inputs, onOpen)
    }
}

/** Full-page editor, opened from ✎ on Now or from Settings → General. Changes save at once. */
@Composable
fun QuickTilesEditor(inputs: TileInputs, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val chosen = AppSettings.quickTiles
    val full = chosen.size >= MAX_QUICK_TILES
    Surface(modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                ScreenTitle("Quick tiles", Modifier.padding(start = 4.dp).weight(1f))
                Text(
                    "${chosen.size} of $MAX_QUICK_TILES",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Pick up to $MAX_QUICK_TILES tiles for the Now screen. Tapping a tile there opens its details.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Live preview of the row on Now.
                Column(Modifier.animateContentSize()) {
                    if (chosen.isEmpty()) QuickTilesPlaceholder(onClick = null) else QuickTilesRow(chosen, inputs, onOpen = null)
                }

                if (chosen.isNotEmpty()) {
                    SectionTitle("Selected")
                    chosen.forEachIndexed { i, tile ->
                        TileChoiceRow(
                            tile = tile,
                            checked = true,
                            enabled = true,
                            onToggle = { AppSettings.updateQuickTiles(chosen.toggle(tile)) },
                            onUp = if (i > 0) ({ AppSettings.updateQuickTiles(chosen.move(tile, -1)) }) else null,
                            onDown = if (i < chosen.lastIndex) ({ AppSettings.updateQuickTiles(chosen.move(tile, +1)) }) else null,
                            showArrows = chosen.size > 1,
                        )
                    }
                }
                SectionTitle("Available")
                QuickTile.entries.filter { it !in chosen }.forEach { tile ->
                    TileChoiceRow(
                        tile = tile,
                        checked = false,
                        enabled = !full,
                        onToggle = { AppSettings.updateQuickTiles(chosen.toggle(tile)) },
                        onUp = null,
                        onDown = null,
                        showArrows = false,
                    )
                }
                if (full) {
                    Text(
                        "You have $MAX_QUICK_TILES tiles — switch one off to pick another.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** One line in the editor: icon, name, ↑/↓ (selected only), switch. */
@Composable
private fun TileChoiceRow(
    tile: QuickTile,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    showArrows: Boolean,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                quickTileIcon(tile), contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp),
            )
            Text(
                tile.label,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 12.dp).weight(1f),
            )
            if (showArrows) {
                IconButton(onClick = { onUp?.invoke() }, enabled = onUp != null) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
                }
                IconButton(onClick = { onDown?.invoke() }, enabled = onDown != null) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
                }
            }
            Switch(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled)
        }
    }
}
