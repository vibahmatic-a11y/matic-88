package com.example.ui.developer

import android.content.Context
import android.widget.Toast
import androidx.core.content.edit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.LiveConfig
import org.json.JSONArray
import org.json.JSONObject

private const val DEV_TICKER_PRESETS_PREF = "vmchat_dev_text_presets"
private const val DEV_TICKER_PRESETS_KEY = "presets_json"

private val KalamFontFamily by lazy {
    FontFamily(Font(R.font.kalam, FontWeight.Normal))
}

internal fun resolveTickerFontFamily(name: String): FontFamily {
    return when (LiveConfig.sanitizeTickerFont(name)) {
        "Kalam" -> KalamFontFamily
        "Serif" -> FontFamily.Serif
        "Mono" -> FontFamily.Monospace
        "Cursive" -> FontFamily.Cursive
        else -> FontFamily.SansSerif
    }
}

internal fun resolveTickerColor(name: String): Color {
    return when (name.trim().lowercase()) {
        "green" -> Color(0xFF22FF00)
        "emerald" -> Color(0xFF10B981)
        "white" -> Color(0xFFFFFFFF)
        "yellow" -> Color(0xFFFACC15)
        "cyan" -> Color(0xFF22D3EE)
        "red" -> Color(0xFFEF4444)
        "orange" -> Color(0xFFFB923C)
        "pink" -> Color(0xFFF472B6)
        "blue" -> Color(0xFF3B82F6)
        "black" -> Color(0xFF000000)
        else -> Color(0xFF22FF00)
    }
}

private data class TickerPreset(
    val id: String,
    val label: String,
    val text: String,
    val visible: Boolean,
    val font: String,
    val textColor: String,
    val outline: Boolean,
    val outlineColor: String,
    val scroll: Boolean,
    val speed: Long,
)

private fun loadTickerPresets(context: Context): List<TickerPreset> {
    val raw = context.getSharedPreferences(DEV_TICKER_PRESETS_PREF, Context.MODE_PRIVATE)
        .getString(DEV_TICKER_PRESETS_KEY, null)
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifBlank { "preset_$i" }
                val text = obj.optString("text", "")
                val label = obj.optString("label", "").ifBlank { text.take(28).ifBlank { "Preset ${i + 1}" } }
                add(
                    TickerPreset(
                        id = id,
                        label = label,
                        text = text,
                        visible = obj.optBoolean("visible", true),
                        font = LiveConfig.sanitizeTickerFont(obj.optString("font", "Kalam")),
                        textColor = LiveConfig.sanitizeTickerTextColor(obj.optString("textColor", "green")),
                        outline = obj.optBoolean("outline", true),
                        outlineColor = LiveConfig.sanitizeTickerOutlineColor(obj.optString("outlineColor", "black")),
                        scroll = obj.optBoolean("scroll", true),
                        speed = obj.optLong("speed", 50L).coerceIn(10L, 150L),
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveTickerPresets(context: Context, presets: List<TickerPreset>) {
    val arr = JSONArray()
    presets.take(25).forEach { p ->
        arr.put(
            JSONObject().apply {
                put("id", p.id)
                put("label", p.label)
                put("text", p.text)
                put("visible", p.visible)
                put("font", p.font)
                put("textColor", p.textColor)
                put("outline", p.outline)
                put("outlineColor", p.outlineColor)
                put("scroll", p.scroll)
                put("speed", p.speed)
            }
        )
    }
    context.getSharedPreferences(DEV_TICKER_PRESETS_PREF, Context.MODE_PRIVATE)
        .edit {
            putString(DEV_TICKER_PRESETS_KEY, arr.toString())
        }
}

@Composable
internal fun LiveTickerTextContent(
    text: String,
    fontName: String,
    textColorName: String,
    outline: Boolean,
    outlineColorName: String,
    scroll: Boolean,
    speed: Long,
    fontSize: TextUnit = 16.sp,
    modifier: Modifier = Modifier,
) {
    val fontFamily = remember(fontName) { resolveTickerFontFamily(fontName) }
    val fillColor = remember(textColorName) { resolveTickerColor(textColorName) }
    val strokeColor = remember(outlineColorName) { resolveTickerColor(outlineColorName) }
    val cleanDisplayText = remember(text) {
        text.trim().replace("\r\n", " ").replace('\n', ' ')
    }
    val velocityDp = remember(speed) {
        val factor = (speed.coerceIn(10L, 150L) / 50f)
        (36f * factor).dp
    }
    val baseStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = fontSize,
        fontWeight = FontWeight.Bold,
        lineHeight = fontSize * 1.2f,
    )

    val containerModifier = if (scroll) {
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .basicMarquee(
                iterations = Int.MAX_VALUE,
                velocity = velocityDp,
            )
    } else {
        modifier
            .fillMaxWidth()
            .clipToBounds()
    }

    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.CenterStart,
    ) {
        if (outline) {
            Text(
                text = cleanDisplayText,
                style = baseStyle.copy(
                    color = strokeColor,
                    drawStyle = Stroke(width = 5f, join = StrokeJoin.Round),
                ),
                maxLines = if (scroll) 1 else 2,
                softWrap = !scroll,
                overflow = if (scroll) TextOverflow.Clip else TextOverflow.Ellipsis,
            )
        }
        Text(
            text = cleanDisplayText,
            style = baseStyle.copy(color = fillColor),
            maxLines = if (scroll) 1 else 2,
            softWrap = !scroll,
            overflow = if (scroll) TextOverflow.Clip else TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LiveTickerBroadcastBar(
    config: LiveConfig,
    modifier: Modifier = Modifier,
) {
    if (!config.tickerVisible || config.tickerText.isBlank()) return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .testTag("live_ticker_broadcast_bar"),
        color = Color(0xFF060807),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                LiveTickerTextContent(
                    text = config.tickerText,
                    fontName = config.tickerFont,
                    textColorName = config.tickerTextColor,
                    outline = config.tickerOutline,
                    outlineColorName = config.tickerOutlineColor,
                    scroll = config.tickerScroll,
                    speed = config.tickerSpeed,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
internal fun DevTextBroadcastTab(
    liveConfig: LiveConfig,
    isSaving: Boolean,
    controlsMessage: String?,
    onSaveLiveTicker: (
        tickerVisible: Boolean,
        tickerText: String,
        tickerFont: String,
        tickerTextColor: String,
        tickerOutline: Boolean,
        tickerOutlineColor: String,
        tickerScroll: Boolean,
        tickerSpeed: Long,
    ) -> Unit,
) {
    val context = LocalContext.current
    var tickerText by remember(liveConfig.tickerText) { mutableStateOf(liveConfig.tickerText) }
    var visible by remember(liveConfig.tickerVisible) { mutableStateOf(liveConfig.tickerVisible) }
    var fontName by remember(liveConfig.tickerFont) { mutableStateOf(liveConfig.tickerFont) }
    var textColorName by remember(liveConfig.tickerTextColor) { mutableStateOf(liveConfig.tickerTextColor) }
    var outline by remember(liveConfig.tickerOutline) { mutableStateOf(liveConfig.tickerOutline) }
    var outlineColorName by remember(liveConfig.tickerOutlineColor) { mutableStateOf(liveConfig.tickerOutlineColor) }
    var scroll by remember(liveConfig.tickerScroll) { mutableStateOf(liveConfig.tickerScroll) }
    var speedFloat by remember(liveConfig.tickerSpeed) {
        mutableFloatStateOf(liveConfig.tickerSpeed.coerceIn(10L, 150L).toFloat())
    }

    var presets by remember { mutableStateOf(loadTickerPresets(context)) }
    var selectedPresetId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        presets = loadTickerPresets(context)
    }

    val selectedPreset = remember(presets, selectedPresetId) {
        presets.firstOrNull { it.id == selectedPresetId }
    }

    val hasUnsavedChanges = visible != liveConfig.tickerVisible ||
        tickerText != liveConfig.tickerText ||
        fontName != liveConfig.tickerFont ||
        textColorName != liveConfig.tickerTextColor ||
        outline != liveConfig.tickerOutline ||
        outlineColorName != liveConfig.tickerOutlineColor ||
        scroll != liveConfig.tickerScroll ||
        speedFloat.toLong().coerceIn(10L, 150L) != liveConfig.tickerSpeed
    val isLiveNow = liveConfig.tickerVisible && liveConfig.tickerText.isNotBlank()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF2B2D30),
                border = BorderStroke(1.dp, Color(0xFF43464B)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(id = R.string.dev_text_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = when {
                            hasUnsavedChanges -> Color(0xFF78350F)
                            isLiveNow -> Color(0xFF14532D)
                            else -> Color(0xFF3F3F46)
                        },
                    ) {
                        Text(
                            text = when {
                                hasUnsavedChanges -> "TAP SAVE TO APPLY"
                                isLiveNow -> "ON AIR"
                                else -> "HIDDEN"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                hasUnsavedChanges -> Color(0xFFFDE68A)
                                isLiveNow -> Color(0xFF4ADE80)
                                else -> Color(0xFFD4D4D8)
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            val triggerSave: (Boolean) -> Unit = { targetVisible ->
                if (targetVisible && tickerText.isBlank()) {
                    Toast.makeText(
                        context,
                        "Type some words first, then tap Save Live.",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else if (!isSaving) {
                    onSaveLiveTicker(
                        targetVisible,
                        tickerText,
                        fontName,
                        textColorName,
                        outline,
                        outlineColorName,
                        scroll,
                        speedFloat.toLong().coerceIn(10L, 150L),
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 520.dp
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TickerInputEditor(
                            tickerText = tickerText,
                            onTextChange = { tickerText = it.take(500) },
                            modifier = Modifier
                                .weight(1.1f)
                                .heightIn(min = 240.dp),
                        )
                        TickerStyleControlsColumn(
                            visible = visible,
                            onVisibleChange = { checked ->
                                visible = checked
                                triggerSave(checked)
                            },
                            fontName = fontName,
                            onFontChange = { fontName = it },
                            textColorName = textColorName,
                            onTextColorChange = { textColorName = it },
                            outline = outline,
                            onOutlineChange = { outline = it },
                            outlineColorName = outlineColorName,
                            onOutlineColorChange = { outlineColorName = it },
                            scroll = scroll,
                            onScrollChange = { scroll = it },
                            speedFloat = speedFloat,
                            onSpeedChange = { speedFloat = it },
                            previewText = tickerText,
                            modifier = Modifier.weight(0.95f),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TickerInputEditor(
                            tickerText = tickerText,
                            onTextChange = { tickerText = it.take(500) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 128.dp),
                        )
                        TickerStyleControlsColumn(
                            visible = visible,
                            onVisibleChange = { checked ->
                                visible = checked
                                triggerSave(checked)
                            },
                            fontName = fontName,
                            onFontChange = { fontName = it },
                            textColorName = textColorName,
                            onTextColorChange = { textColorName = it },
                            outline = outline,
                            onOutlineChange = { outline = it },
                            outlineColorName = outlineColorName,
                            onOutlineColorChange = { outlineColorName = it },
                            scroll = scroll,
                            onScrollChange = { scroll = it },
                            speedFloat = speedFloat,
                            onSpeedChange = { speedFloat = it },
                            previewText = tickerText,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

        // Presets Row matching VirtualDJ TEXT preset bar
        var presetsExpanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(id = R.string.dev_text_presets),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { presetsExpanded = true }
                        .testTag("dev_ticker_presets_dropdown"),
                    color = Color(0xFF1C1D20),
                    border = BorderStroke(1.dp, Color(0xFF43464B)),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = selectedPreset?.label ?: stringResource(id = R.string.dev_text_preset_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = null,
                            tint = Color(0xFFD4D4D8),
                        )
                    }
                }
                DropdownMenu(
                    expanded = presetsExpanded,
                    onDismissRequest = { presetsExpanded = false },
                ) {
                    if (presets.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No saved presets yet") },
                            onClick = { presetsExpanded = false },
                        )
                    } else {
                        presets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    selectedPresetId = preset.id
                                    tickerText = preset.text
                                    visible = preset.visible
                                    fontName = preset.font
                                    textColorName = preset.textColor
                                    outline = preset.outline
                                    outlineColorName = preset.outlineColor
                                    scroll = preset.scroll
                                    speedFloat = preset.speed.toFloat()
                                    presetsExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = {
                    val trimmed = tickerText.trim()
                    if (trimmed.isEmpty()) {
                        Toast.makeText(context, "Enter text before saving a preset.", Toast.LENGTH_SHORT).show()
                        return@IconButton
                    }
                    val newId = "preset_${System.currentTimeMillis()}"
                    val newPreset = TickerPreset(
                        id = newId,
                        label = trimmed.replace('\n', ' ').take(32),
                        text = tickerText,
                        visible = visible,
                        font = fontName,
                        textColor = textColorName,
                        outline = outline,
                        outlineColor = outlineColorName,
                        scroll = scroll,
                        speed = speedFloat.toLong().coerceIn(10L, 150L),
                    )
                    val updated = listOf(newPreset) + presets.filterNot { it.label == newPreset.label }
                    presets = updated
                    selectedPresetId = newId
                    saveTickerPresets(context, updated)
                    Toast.makeText(context, "Preset saved.", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .size(48.dp)
                    .background(Color(0xFF3A3D42), RoundedCornerShape(6.dp))
                    .testTag("dev_ticker_save_preset_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Save,
                    contentDescription = stringResource(id = R.string.dev_text_save_preset_desc),
                    tint = Color.White,
                )
            }

            IconButton(
                enabled = selectedPreset != null,
                onClick = {
                    val targetId = selectedPresetId ?: return@IconButton
                    val updated = presets.filterNot { it.id == targetId }
                    presets = updated
                    selectedPresetId = updated.firstOrNull()?.id
                    saveTickerPresets(context, updated)
                    Toast.makeText(context, "Preset deleted.", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        if (selectedPreset != null) Color(0xFF3A3D42) else Color(0xFF25272B),
                        RoundedCornerShape(6.dp),
                    )
                    .testTag("dev_ticker_delete_preset_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(id = R.string.dev_text_delete_preset_desc),
                    tint = if (selectedPreset != null) Color.White else Color(0xFF71717A),
                )
            }
        }
        }

        if (!controlsMessage.isNullOrBlank()) {
            Text(
                text = controlsMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("dev_ticker_status_message"),
            )
        }

        Button(
            enabled = !isSaving,
            onClick = {
                if (visible && tickerText.isBlank()) {
                    Toast.makeText(context, "Type some words first before making it visible.", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                onSaveLiveTicker(
                    visible,
                    tickerText,
                    fontName,
                    textColorName,
                    outline,
                    outlineColorName,
                    scroll,
                    speedFloat.toLong().coerceIn(10L, 150L),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("dev_ticker_save_button"),
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(stringResource(id = R.string.dev_text_save_live))
        }
    }
}

@Composable
private fun TickerInputEditor(
    tickerText: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = tickerText,
        onValueChange = onTextChange,
        placeholder = {
            Text(
                text = stringResource(id = R.string.dev_text_input_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF9CA3AF),
            )
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color(0xFF17181A),
            unfocusedContainerColor = Color(0xFF17181A),
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color(0xFF43464B),
        ),
        modifier = modifier.testTag("dev_ticker_text_input"),
        minLines = 5,
        maxLines = 8,
    )
}

@Composable
private fun TickerStyleControlsColumn(
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    fontName: String,
    onFontChange: (String) -> Unit,
    textColorName: String,
    onTextColorChange: (String) -> Unit,
    outline: Boolean,
    onOutlineChange: (Boolean) -> Unit,
    outlineColorName: String,
    onOutlineColorChange: (String) -> Unit,
    scroll: Boolean,
    onScrollChange: (Boolean) -> Unit,
    speedFloat: Float,
    onSpeedChange: (Float) -> Unit,
    previewText: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onVisibleChange(!visible) }
                .testTag("dev_ticker_visible_checkbox"),
        ) {
            Checkbox(checked = visible, onCheckedChange = onVisibleChange)
            Text(
                text = stringResource(id = R.string.dev_text_visible),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        StudioDropdownSelector(
            label = fontName,
            options = LiveConfig.ALLOWED_TICKER_FONTS,
            containerColor = Color(0xFF1C1D20),
            textColor = Color.White,
            onSelect = onFontChange,
            modifier = Modifier.testTag("dev_ticker_font_dropdown"),
        )

        val swatchColor = resolveTickerColor(textColorName)
        val swatchLabelColor = if (textColorName in listOf("green", "white", "yellow", "cyan", "orange", "emerald")) {
            Color.Black
        } else {
            Color.White
        }
        StudioDropdownSelector(
            label = textColorName,
            options = LiveConfig.ALLOWED_TICKER_COLORS,
            containerColor = swatchColor,
            textColor = swatchLabelColor,
            onSelect = onTextColorChange,
            modifier = Modifier.testTag("dev_ticker_color_dropdown"),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onOutlineChange(!outline) }
                .testTag("dev_ticker_outline_checkbox"),
        ) {
            Checkbox(checked = outline, onCheckedChange = onOutlineChange)
            Text(
                text = stringResource(id = R.string.dev_text_outline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        StudioDropdownSelector(
            label = outlineColorName,
            options = LiveConfig.ALLOWED_TICKER_OUTLINE_COLORS,
            containerColor = Color(0xFF1C1D20),
            textColor = Color.White,
            onSelect = onOutlineColorChange,
            modifier = Modifier.testTag("dev_ticker_outline_color_dropdown"),
        )

        // Black Live Preview Window matching VirtualDJ preview pane
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(Color.Black, RoundedCornerShape(4.dp))
                .border(1.dp, Color(0xFF3F3F46), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("dev_ticker_preview_box"),
            contentAlignment = Alignment.TopStart,
        ) {
            LiveTickerTextContent(
                text = previewText.ifBlank { "VM Chat Live Ticker Preview" },
                fontName = fontName,
                textColorName = textColorName,
                outline = outline,
                outlineColorName = outlineColorName,
                scroll = scroll,
                speed = speedFloat.toLong().coerceIn(10L, 150L),
                fontSize = 13.sp,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable { onScrollChange(!scroll) }
                    .testTag("dev_ticker_scroll_checkbox"),
            ) {
                Checkbox(checked = scroll, onCheckedChange = onScrollChange)
                Text(
                    text = stringResource(id = R.string.dev_text_scroll),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.dev_text_speed, speedFloat.toInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = speedFloat,
                    onValueChange = onSpeedChange,
                    valueRange = 10f..150f,
                    enabled = scroll,
                    modifier = Modifier.testTag("dev_ticker_speed_slider"),
                )
            }
        }
    }
}

@Composable
private fun StudioDropdownSelector(
    label: String,
    options: List<String>,
    containerColor: Color,
    textColor: Color,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(4.dp))
                .clickable { expanded = true },
            color = containerColor,
            border = BorderStroke(1.dp, Color(0xFF43464B)),
            shape = RoundedCornerShape(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = textColor,
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
