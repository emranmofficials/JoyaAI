package com.aponai.assistant.features.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aponai.assistant.R
import com.aponai.assistant.ui.theme.AponShapeTokens
import com.aponai.assistant.ui.theme.AponTypographyTokens
import com.aponai.assistant.ui.theme.LocalJoyaColors

/**
 * Four-stage onboarding progress (01/04 … 04/04).
 *
 * Derived directly from [OnboardingStep] (the coordinator's real route), so Back
 * navigation decreases it automatically and no duplicate progress state exists.
 */
@Composable
fun OnboardingProgressHeader(
    step: OnboardingStep,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val stageLabelRes = when (step) {
        OnboardingStep.PROFILE -> R.string.onboarding_stage_welcome
        OnboardingStep.ASSISTANT -> R.string.onboarding_stage_assistant
        OnboardingStep.PERMISSIONS -> R.string.onboarding_stage_setup
        OnboardingStep.CONFIRMATION -> R.string.onboarding_stage_finish
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.onboarding_stage_progress, step.stepNumber, step.total) +
                    " · " + stringResource(stageLabelRes),
                style = AponTypographyTokens.label.copy(fontSize = 11.5.sp),
                color = colors.accentCyan
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OnboardingStep.entries.forEach { stage ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(AponShapeTokens.pill)
                        .background(
                            if (stage.index <= step.index) colors.accentEmerald else colors.pillFill
                        )
                )
            }
        }
    }
}
