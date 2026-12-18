package com.aponai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.ui.orb.JoyaOrb
import com.aponai.assistant.ui.orb.OrbState
import com.aponai.assistant.ui.orb.OrbStyle
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Interactive 10 Futuristic Orbs gallery inside Settings:
 * - Live top preview stage with voice-state switcher & energy slider
 * - 2-column grid of all 10 live animated Orbs saved persistently via JoyaPreferences
 */
@Composable
fun OrbGalleryScreen(
    selectedOrb: OrbStyle,
    onSelectOrb: (OrbStyle) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var previewState by remember { mutableStateOf(OrbState.SPEAKING) }
    var previewEnergy by remember { mutableFloatStateOf(0.72f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.orb_gallery_title),
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
            )
            Text(
                text = stringResource(R.string.action_back),
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onBack
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            )
        }

        // Interactive Top Live Preview Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.card)
                .border(hairline, colors.accentCyan.copy(alpha = 0.34f), RoundedCornerShape(22.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            JoyaOrb(
                state = previewState,
                audioLevel = previewEnergy,
                pulseEnabled = true,
                onClick = {
                    val order = listOf(
                        OrbState.STANDBY,
                        OrbState.LISTENING,
                        OrbState.THINKING,
                        OrbState.SPEAKING,
                        OrbState.SLEEPING
                    )
                    previewState = order[(order.indexOf(previewState) + 1) % order.size]
                },
                orbSize = 156.dp,
                orbStyle = selectedOrb
            )

            Text(
                text = "${selectedOrb.displayNameBn} · ${selectedOrb.displayNameEn}",
                style = JoyaTextStyles.rowTitle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                color = colors.foreground,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
            ) {
                listOf(
                    OrbState.STANDBY to "প্রস্তুত",
                    OrbState.LISTENING to "শুনছি",
                    OrbState.THINKING to "ভাবছি",
                    OrbState.SPEAKING to "কথা বলছে",
                    OrbState.SLEEPING to "স্লিপ"
                ).forEach { (st, lbl) ->
                    val active = previewState == st
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) colors.accentCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                            .border(
                                hairline,
                                if (active) colors.accentCyan else colors.cardBorder,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { previewState = st }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = lbl,
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                            color = if (active) colors.foreground else colors.secondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.orb_energy_label),
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                    color = colors.secondary
                )
                Slider(
                    value = previewEnergy,
                    onValueChange = { previewEnergy = it },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentCyan,
                        activeTrackColor = colors.accentCyan,
                        inactiveTrackColor = colors.divider
                    )
                )
            }
        }

        // 2-Column Live Grid of All 10 Futuristic Orbs
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OrbStyle.entries.chunked(2).forEach { rowOrbs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowOrbs.forEach { orb ->
                        val isSelected = orb == selectedOrb
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (isSelected) {
                                        Brush.linearGradient(
                                            listOf(
                                                colors.accentCyan.copy(alpha = 0.16f),
                                                colors.accentPurple.copy(alpha = 0.14f)
                                            )
                                        )
                                    } else {
                                        Brush.linearGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.045f),
                                                Color.White.copy(alpha = 0.03f)
                                            )
                                        )
                                    }
                                )
                                .border(
                                    hairline,
                                    if (isSelected) colors.accentCyan.copy(alpha = 0.65f) else colors.cardBorder,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button
                                ) { onSelectOrb(orb) }
                                .padding(horizontal = 10.dp, vertical = 12.dp)
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.accentCyan)
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.orb_active_badge),
                                        style = JoyaTextStyles.bodyLight.copy(
                                            fontSize = 8.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        ),
                                        color = Color(0xFF040711)
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                JoyaOrb(
                                    state = OrbState.STANDBY,
                                    audioLevel = 0.28f,
                                    pulseEnabled = true,
                                    onClick = {},
                                    orbSize = 68.dp,
                                    orbStyle = orb,
                                    interactive = false
                                )
                                Text(
                                    text = orb.displayNameBn,
                                    style = JoyaTextStyles.rowTitle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = colors.foreground,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = orb.displayNameEn,
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 10.sp),
                                    color = colors.accentCyan,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = orb.descBn,
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 10.sp, lineHeight = 13.5.sp),
                                    color = colors.secondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (rowOrbs.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
