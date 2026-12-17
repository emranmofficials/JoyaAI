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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.R
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome localized Help & Support guide covering voice, wake word, Sleep Mode,
 * Personality Mode, API key, Memory, tools, FAQ, troubleshooting, and honest contact status.
 */
@Composable
fun HelpSupportScreen(
    onBack: () -> Unit
) {
    val colors = LocalJoyaColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_help),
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

        HelpGuideCard(
            title = stringResource(R.string.help_intro_title),
            body = stringResource(R.string.help_intro_body)
        )
        HelpGuideCard(
            title = stringResource(R.string.help_config_title),
            body = stringResource(R.string.help_config_body)
        )
        HelpGuideCard(
            title = stringResource(R.string.help_tools_title),
            body = stringResource(R.string.help_tools_body)
        )
        HelpGuideCard(
            title = stringResource(R.string.help_faq_title),
            body = stringResource(R.string.help_faq_body)
        )
        HelpGuideCard(
            title = stringResource(R.string.help_support_title),
            body = stringResource(R.string.help_support_unconfigured)
        )

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun HelpGuideCard(title: String, body: String) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(hairline, colors.divider, RoundedCornerShape(10.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = JoyaTextStyles.statusLabel.copy(fontSize = 10.sp, letterSpacing = 1.6.sp),
            color = colors.secondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = JoyaTextStyles.bodyLight,
            color = colors.foreground
        )
    }
}
