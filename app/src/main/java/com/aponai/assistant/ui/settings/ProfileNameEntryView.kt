package com.aponai.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome editor for the user's preferred name used in Gemini Live context.
 */
@Composable
fun ProfileNameEntryView(
    initialName: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    var nameInput by remember { mutableStateOf(initialName) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "user name",
                style = JoyaTextStyles.statusLabel,
                color = colors.foreground
            )
            Text(
                text = "cancel",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onCancel
                    )
                    .padding(4.dp)
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "Your AI Assistant uses your name occasionally for natural replies.",
            style = JoyaTextStyles.bodyLight,
            color = colors.secondary
        )

        Spacer(modifier = Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(hairline, colors.divider, RoundedCornerShape(8.dp))
                .background(colors.surface, RoundedCornerShape(8.dp))
                .padding(horizontal = 14.dp, vertical = 16.dp)
        ) {
            if (nameInput.isEmpty()) {
                Text(
                    text = "your name (optional)",
                    style = JoyaTextStyles.rowTitle,
                    color = colors.secondary
                )
            }
            BasicTextField(
                value = nameInput,
                onValueChange = { if (it.length <= 40) nameInput = it },
                singleLine = true,
                textStyle = JoyaTextStyles.rowTitle.copy(color = colors.foreground),
                cursorBrush = SolidColor(colors.foreground),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "clear",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { nameInput = "" }
                    .padding(vertical = 8.dp)
            )

            Text(
                text = "save",
                style = JoyaTextStyles.actionLink,
                color = colors.foreground,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSave(nameInput.trim()) }
                    .padding(vertical = 8.dp)
            )
        }
    }
}
