package com.aponai.assistant.ui.settings

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.aponai.assistant.data.JoyaVoice
import com.aponai.assistant.live.GeminiLiveClient
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch

/**
 * Monochrome API key entry screen with paste, clear, test (real WebSocket setupComplete check),
 * save, and cancel actions.
 */
@Composable
fun ApiKeyEntryView(
    initialKey: String,
    currentVoice: JoyaVoice,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hairline = with(LocalDensity.current) { 1.toDp() }

    var input by remember { mutableStateOf(initialKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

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
                text = "api key",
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

        Spacer(modifier = Modifier.height(36.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(hairline, colors.divider, RoundedCornerShape(8.dp))
                .background(colors.surface, RoundedCornerShape(8.dp))
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (input.isEmpty()) {
                    Text(
                        text = "paste gemini api key",
                        style = JoyaTextStyles.rowValue,
                        color = colors.secondary
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        testStatus = null
                    },
                    singleLine = true,
                    textStyle = JoyaTextStyles.rowValue.copy(color = colors.foreground),
                    cursorBrush = SolidColor(colors.foreground),
                    visualTransformation = if (keyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) { keyVisible = !keyVisible }
                    .semantics {
                        contentDescription = if (keyVisible) "Hide API key" else "Show API key"
                    },
                contentAlignment = Alignment.Center
            ) {
                EyeToggleGlyph(visible = keyVisible, color = colors.secondary)
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "paste",
                style = JoyaTextStyles.actionLink,
                color = colors.foreground,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clipText = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
                        if (!clipText.isNullOrEmpty()) {
                            input = clipText
                            testStatus = null
                        }
                    }
                    .padding(vertical = 8.dp)
            )

            Text(
                text = "clear",
                style = JoyaTextStyles.actionLink,
                color = colors.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        input = ""
                        testStatus = null
                        onClear()
                    }
                    .padding(vertical = 8.dp)
            )

            Text(
                text = if (testing) "testing" else "test",
                style = JoyaTextStyles.actionLink,
                color = colors.foreground,
                modifier = Modifier
                    .clickable(
                        enabled = !testing && input.isNotBlank(),
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        testing = true
                        testStatus = null
                        val candidate = input.trim()
                        scope.launch {
                            val ok = GeminiLiveClient.testConnection(candidate, currentVoice.apiName)
                            testing = false
                            testStatus = if (ok) "ok" else "failed"
                        }
                    }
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
                    ) {
                        onSave(input.trim())
                    }
                    .padding(vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        HorizontalDivider(thickness = hairline, color = colors.divider)
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = when {
                testStatus != null -> "connection: $testStatus"
                testing -> "opening live socket..."
                else -> "stored only in encrypted device storage."
            },
            style = JoyaTextStyles.statusLabel,
            color = if (testStatus == "ok") colors.foreground else colors.secondary
        )
    }
}

@Composable
private fun EyeToggleGlyph(visible: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.5.dp.toPx()
        val w = size.width
        val h = size.height
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.10f, h * 0.24f),
            size = Size(w * 0.80f, h * 0.52f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.10f, h * 0.24f),
            size = Size(w * 0.80f, h * 0.52f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawCircle(
            color = color,
            radius = w * 0.11f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = stroke)
        )
        if (!visible) {
            drawLine(
                color = color,
                start = Offset(w * 0.16f, h * 0.82f),
                end = Offset(w * 0.84f, h * 0.18f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}
