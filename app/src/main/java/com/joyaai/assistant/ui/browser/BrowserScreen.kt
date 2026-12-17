package com.joyaai.assistant.ui.browser

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joyaai.assistant.R
import com.joyaai.assistant.browser.InAppBrowserBridge
import com.joyaai.assistant.ui.theme.JoyaTextStyles
import com.joyaai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch

private data class BrowserBookmark(
    val label: String,
    val url: String,
    val subtitle: String,
    val accent: Color
)

private val defaultBookmarks = listOf(
    BrowserBookmark("Google", "https://www.google.com", "সার্চ ইঞ্জিন", Color(0xFF38BDF8)),
    BrowserBookmark("YouTube", "https://m.youtube.com", "ভিডিও ও গান", Color(0xFFF87171)),
    BrowserBookmark("Wikipedia", "https://bn.wikipedia.org", "বাংলা বিশ্বকোষ", Color(0xFFA78BFA)),
    BrowserBookmark("Prothom Alo", "https://www.prothomalo.com", "সর্বশেষ সংবাদ", Color(0xFFFBBF24))
)

/**
 * Shared Smart In-App Browser used by BOTH the user and Joya AI (`in_app_browser` tool):
 * Retains live WebView state via [InAppBrowserBridge] across tabs so Joya can search,
 * open links, read page contents aloud in Voice, or summarize pages into Chat.
 */
@Composable
fun BrowserScreen(
    browserBridge: InAppBrowserBridge? = null,
    onAskJoyaWithPageContext: (prompt: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val activeBridge = remember(browserBridge, context) {
        browserBridge ?: InAppBrowserBridge(context)
    }
    val pageState by activeBridge.pageState.collectAsStateWithLifecycle()

    var omniboxText by rememberSaveable { mutableStateOf(pageState.url) }
    var showBookmarksHome by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pageState.url) {
        if (pageState.url.isNotBlank()) {
            omniboxText = pageState.url
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Glass Omnibox matching `.browser-bar`
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.044f))
                .border(hairline, Color.White.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val backCd = stringResource(R.string.browser_back_cd)
            Text(
                text = "‹",
                style = JoyaTextStyles.rowTitle.copy(fontSize = 18.sp),
                color = if (pageState.canGoBack) colors.foreground else colors.mutedControl,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        enabled = pageState.canGoBack,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) { activeBridge.goBackByUser() }
                    .semantics { contentDescription = backCd }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )

            Text(
                text = if (pageState.url.startsWith("https://")) "🔒" else "🌐",
                fontSize = 12.sp
            )

            Box(modifier = Modifier.weight(1f)) {
                if (omniboxText.isEmpty()) {
                    Text(
                        text = stringResource(R.string.browser_url_hint),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
                        color = colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = omniboxText,
                    onValueChange = { omniboxText = it },
                    textStyle = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp, color = colors.foreground),
                    cursorBrush = SolidColor(colors.accentCyan),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            showBookmarksHome = false
                            activeBridge.navigateByUser(omniboxText)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "⊞",
                style = JoyaTextStyles.rowTitle.copy(fontSize = 15.sp),
                color = if (showBookmarksHome) colors.accentCyan else colors.secondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) { showBookmarksHome = !showBookmarksHome }
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )

            val reloadCd = stringResource(R.string.browser_reload_cd)
            Text(
                text = if (pageState.isLoading) "✕" else "↻",
                style = JoyaTextStyles.rowTitle.copy(fontSize = 15.sp),
                color = colors.accentCyan,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) { activeBridge.reloadOrStopByUser() }
                    .semantics { contentDescription = reloadCd }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        // Mockup Summary Banner (`summary-banner`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            colors.accentCyan.copy(alpha = 0.12f),
                            colors.accentPurple.copy(alpha = 0.12f)
                        )
                    )
                )
                .border(hairline, colors.accentCyan.copy(alpha = 0.24f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = pageState.title.ifBlank { "Joya Smart Browser" },
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = pageState.url,
                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                    color = colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF7DD3FC), Color(0xFF818CF8))
                        )
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button
                    ) {
                        scope.launch {
                            val (title, url, excerpt) = activeBridge.extractCurrentPageExcerpt()
                            val prompt = buildString {
                                appendLine("এই ওয়েবপেজটি বাংলায় সংক্ষেপে বুঝিয়ে বলো:")
                                appendLine("শিরোনাম: $title")
                                appendLine("URL: $url")
                                if (excerpt.isNotBlank()) {
                                    appendLine("\nমূল অংশ:\n$excerpt")
                                }
                            }
                            onAskJoyaWithPageContext(prompt)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = "পেজ সারাংশ",
                    style = JoyaTextStyles.bodyLight.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(0xFF060911)
                )
            }
        }

        if (showBookmarksHome) {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                defaultBookmarks.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        pair.forEach { bm ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.082f))
                                    .border(hairline, colors.cardBorder, RoundedCornerShape(16.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        showBookmarksHome = false
                                        activeBridge.navigateByUser(bm.url)
                                    }
                                    .padding(13.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(bm.accent)
                                )
                                Text(
                                    text = bm.label,
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = colors.foreground
                                )
                                Text(
                                    text = bm.subtitle,
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                    color = colors.secondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Persistent Shared Android WebView
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .border(hairline, colors.cardBorder, RoundedCornerShape(22.dp))
        ) {
            AndroidView(
                factory = { ctx ->
                    val wv = activeBridge.obtainWebView(ctx)
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv
                },
                modifier = Modifier.fillMaxSize()
            )
            if (pageState.isLoading && pageState.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { pageState.progress / 100f },
                    color = colors.accentCyan,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .align(Alignment.TopCenter)
                )
            }
        }
    }
}
