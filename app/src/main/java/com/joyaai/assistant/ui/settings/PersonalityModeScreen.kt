package com.joyaai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.R
import com.joyaai.assistant.data.PersonalityMode
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome selector for Joya's conversation Personality Mode (Assistant, Girlfriend, Friend).
 */
@Composable
fun PersonalityModeScreen(
    selectedMode: PersonalityMode,
    onSelectMode: (PersonalityMode) -> Unit,
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_personality),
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

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.personality_note),
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(20.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonalityMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                val title = stringResource(mode.titleRes)
                val desc = stringResource(mode.descriptionRes)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.foreground else colors.surface)
                        .border(
                            width = hairline,
                            color = if (isSelected) colors.foreground else colors.divider,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .semantics { selected = isSelected }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton
                        ) { onSelectMode(mode) }
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = JoyaTextStyles.rowTitle,
                            color = if (isSelected) colors.background else colors.foreground
                        )
                        Text(
                            text = if (isSelected) "●" else "○",
                            style = JoyaTextStyles.statusLabel.copy(fontSize = 12.sp),
                            color = if (isSelected) colors.background else colors.secondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = desc,
                        style = JoyaTextStyles.bodyLight,
                        color = if (isSelected) colors.background.copy(alpha = 0.84f) else colors.secondary
                    )
                }
            }
        }
    }
}
