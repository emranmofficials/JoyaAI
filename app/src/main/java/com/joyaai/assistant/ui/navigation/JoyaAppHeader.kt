package com.joyaai.assistant.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.joyaai.assistant.R
import com.joyaai.assistant.notifications.NotificationPolicy
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors

/**
 * Global Joya AI header inspired by the Midnight Cyan/Purple prototype:
 * - Left: 40dp animated cyan/purple mini sphere logo + "Joya AI" + "LIVE" badge + localized subtitle.
 * - Right: Contextual clear-chat action (when on Chat tab with messages) + notification bell button.
 */
@Composable
fun JoyaAppHeader(
    onNotificationClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVoiceActive: Boolean = false,
    showClearChat: Boolean = false,
    unreadNotificationCount: Int = 0,
    onClearChatClick: () -> Unit = {},
    title: String = stringResource(R.string.header_app_name),
    subtitle: String = stringResource(R.string.header_subtitle)
) {
    val colors = LocalJoyaColors.current
    val hairline = with(LocalDensity.current) { 1.toDp() }
    val logoDescription = stringResource(R.string.header_logo_cd)
    val bellDescription = stringResource(R.string.notifications_bell_cd)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background.copy(alpha = 0.90f))
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                JoyaBrandLogoTile(
                    contentDesc = logoDescription,
                    accentCyan = colors.accentCyan
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = JoyaTextStyles.rowTitle.copy(
                                fontSize = 17.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            ),
                            color = colors.foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isVoiceActive) {
                                        colors.accentCyan.copy(alpha = 0.22f)
                                    } else {
                                        colors.accentCyan.copy(alpha = 0.14f)
                                    }
                                )
                                .border(
                                    width = hairline,
                                    color = colors.accentCyan.copy(alpha = if (isVoiceActive) 0.55f else 0.28f),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isVoiceActive) "LIVE" else stringResource(R.string.header_badge),
                                style = JoyaTextStyles.statusLabel.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = if (isVoiceActive) 0.9.sp else 0.4.sp
                                ),
                                color = colors.accentCyan
                            )
                        }
                    }

                    Text(
                        text = subtitle,
                        style = JoyaTextStyles.bodyLight.copy(
                            fontSize = 12.sp,
                            lineHeight = 15.sp
                        ),
                        color = colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = showClearChat,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(hairline, colors.cardBorder, RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onClearChatClick
                            )
                            .semantics { contentDescription = "Clear or reset current conversation" },
                        contentAlignment = Alignment.Center
                    ) {
                        TrashIcon(color = colors.secondary)
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onNotificationClick
                        )
                        .semantics { contentDescription = bellDescription },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.04f))
                            .border(hairline, colors.cardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        BellIcon(color = colors.foreground)
                    }
                    val badgeText = NotificationPolicy.formatUnreadBadgeCount(unreadNotificationCount)
                    if (badgeText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(colors.accentCyan)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = badgeText,
                                style = JoyaTextStyles.bodyLight.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                color = Color(0xFF040711)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = hairline, color = colors.divider)
    }
}

@Composable
private fun JoyaBrandLogoTile(
    contentDesc: String,
    accentCyan: Color
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .shadow(
                elevation = 8.dp,
                shape = RoundedCornerShape(12.dp),
                ambientColor = accentCyan.copy(alpha = 0.35f),
                spotColor = accentCyan.copy(alpha = 0.35f)
            )
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F1A))
            .border(1.dp, accentCyan.copy(alpha = 0.32f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.joya_brand_logo),
            contentDescription = contentDesc,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun BellIcon(color: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height

        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.66f)
            lineTo(w * 0.28f, h * 0.40f)
            cubicTo(w * 0.28f, h * 0.23f, w * 0.38f, h * 0.16f, w * 0.50f, h * 0.16f)
            cubicTo(w * 0.62f, h * 0.16f, w * 0.72f, h * 0.23f, w * 0.72f, h * 0.40f)
            lineTo(w * 0.76f, h * 0.66f)
            lineTo(w * 0.84f, h * 0.72f)
            lineTo(w * 0.16f, h * 0.72f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.40f, h * 0.68f),
            size = Size(w * 0.20f, h * 0.16f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun TrashIcon(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        // Top handle + bar
        drawLine(color, Offset(w * 0.18f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), stroke, StrokeCap.Round)
        // Can body
        val path = Path().apply {
            moveTo(w * 0.25f, h * 0.28f)
            lineTo(w * 0.30f, h * 0.84f)
            lineTo(w * 0.70f, h * 0.84f)
            lineTo(w * 0.75f, h * 0.28f)
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
