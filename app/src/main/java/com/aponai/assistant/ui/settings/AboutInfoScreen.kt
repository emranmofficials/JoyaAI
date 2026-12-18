package com.aponai.assistant.ui.settings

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aponai.assistant.R
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Monochrome About & Info screen displaying Apon AI identity, version, Gemini engine state,
 * creator attribution (Imran Mahmud / ইমরান মাহমুদ), and concise copyright notice.
 */
@Composable
fun AboutInfoScreen(
    installedVersion: String,
    hasApiKey: Boolean,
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
                text = stringResource(R.string.settings_about_info),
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

        Spacer(modifier = Modifier.height(20.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.card)
                .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp)
        ) {
            AboutRow(stringResource(R.string.about_name_row), stringResource(R.string.header_app_name))
            HorizontalDivider(thickness = hairline, color = colors.divider)
            AboutRow(stringResource(R.string.about_bengali_name_row), stringResource(R.string.about_bengali_name_val))
            HorizontalDivider(thickness = hairline, color = colors.divider)
            AboutRow(stringResource(R.string.about_tagline_row), stringResource(R.string.header_subtitle))
            HorizontalDivider(thickness = hairline, color = colors.divider)
            AboutRow(stringResource(R.string.settings_version), installedVersion)
            HorizontalDivider(thickness = hairline, color = colors.divider)
            AboutRow(
                stringResource(R.string.about_engine_row),
                if (hasApiKey) {
                    stringResource(R.string.about_engine_configured)
                } else {
                    stringResource(R.string.about_engine_not_configured)
                }
            )
            HorizontalDivider(thickness = hairline, color = colors.divider)
            AboutRow(stringResource(R.string.about_creator_row), stringResource(R.string.about_creator_value))
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.about_description),
            style = JoyaTextStyles.bodyLight,
            color = colors.foreground
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.about_copyright),
            style = JoyaTextStyles.statusLabel,
            color = colors.secondary
        )
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    val colors = LocalJoyaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JoyaTextStyles.rowTitle,
            color = colors.foreground,
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = JoyaTextStyles.rowValue,
            color = colors.secondary,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}
