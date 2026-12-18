package com.aponai.assistant.ui.browser

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aponai.assistant.R
import com.aponai.assistant.browser.InAppBrowserBridge
import com.aponai.assistant.ui.theme.JoyaTextStyles
import com.aponai.assistant.ui.theme.LocalJoyaColors
import kotlinx.coroutines.launch

private data class QuickSiteTile(
    val label: String,
    val badge: String,
    val url: String,
    val accent: Color
)

private data class PortalCard(
    val tag: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val accent: Color
)

private val quickSites = listOf(
    QuickSiteTile("Google", "G", "https://www.google.com", Color(0xFF38BDF8)),
    QuickSiteTile("YouTube", "▶", "https://m.youtube.com", Color(0xFFF87171)),
    QuickSiteTile("Wikipedia", "W", "https://bn.wikipedia.org", Color(0xFFA78BFA)),
    QuickSiteTile("GitHub", "⌘", "https://github.com/emranmofficials/JoyaAI", Color(0xFF34D399))
)

private val banglaPortals = listOf(
    PortalCard("সংবাদ", "প্রথম আলো", "বাংলাদেশ ও বিশ্বের তাজা খবর পড়ুন", "https://www.prothomalo.com", Color(0xFFFBBF24)),
    PortalCard("তথ্যকোষ", "বাংলা উইকিপিডিয়া", "যেকোনো বিষয়ের বাংলা নিবন্ধ ও তথ্য", "https://bn.wikipedia.org", Color(0xFFA78BFA)),
    PortalCard("আন্তর্জাতিক", "বিবিসি বাংলা", "বিশ্লেষণ, বিজ্ঞান ও আন্তর্জাতিক খবর", "https://www.bbc.com/bengali", Color(0xFFF87171)),
    PortalCard("ইংরেজি নিউজ", "The Daily Star", "১ ক্লিকে পুরো পেজ বাংলায় অনুবাদ করুন", "https://www.thedailystar.net", Color(0xFF38BDF8))
)

/**
 * Safari / Arc-inspired Smart In-App Browser shared by User & Apon AI (`in_app_browser` tool):
 * - Unobstructed top reading viewport + slim edge progress indicator
 * - Clean Apon Start dashboard (Google search, trend chips, 4 quick sites, Bangla portal cards)
 * - Floating Apon AI action rail (Summarize, Translate to Bangla, Voice Read-Aloud)
 * - Bottom thumb-friendly URL capsule + Back/Forward/Home/Multi-Tab Switcher/More controls
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(
    browserBridge: InAppBrowserBridge? = null,
    onAskJoyaWithPageContext: (prompt: String) -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalJoyaColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val hairline = with(LocalDensity.current) { 1.toDp() }

    val activeBridge = remember(browserBridge, context) {
        browserBridge ?: InAppBrowserBridge(context)
    }
    val pageState by activeBridge.pageState.collectAsStateWithLifecycle()

    var bottomOmniboxText by rememberSaveable { mutableStateOf(pageState.url) }
    var dashSearchText by rememberSaveable { mutableStateOf("") }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(pageState.url, pageState.isStartPage, pageState.activeTabId) {
        bottomOmniboxText = if (pageState.isStartPage) "" else pageState.url
    }

    fun sendPageAiPrompt(kind: String) {
        if (pageState.isStartPage || pageState.url.isBlank()) {
            onShowMessage("আগে একটি ওয়েবপেজ খুলুন")
            return
        }
        scope.launch {
            val (title, url, excerpt) = activeBridge.extractCurrentPageExcerpt()
            val instruction = when (kind) {
                "translate" -> "এই ওয়েবপেজের মূল বিষয়বস্তু সহজ ও সাবলীল বাংলায় অনুবাদ করে দাও:"
                "speak" -> "এই ওয়েবপেজের মূল তথ্য সংক্ষেপে বাংলায় পড়ে শোনাও ও ব্যাখ্যা করো:"
                else -> "এই ওয়েবপেজটি বাংলায় সংক্ষেপে বুঝিয়ে বলো:"
            }
            val prompt = buildString {
                appendLine(instruction)
                appendLine("শিরোনাম: $title")
                appendLine("URL: $url")
                if (excerpt.isNotBlank()) {
                    appendLine("\nমূল অংশ:\n$excerpt")
                }
            }
            onAskJoyaWithPageContext(prompt)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Maximized Viewport Card (~82%+ of Browser area)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF070B14))
                    .border(hairline, colors.cardBorder, RoundedCornerShape(22.dp))
            ) {
                if (pageState.isStartPage) {
                    // Clean Apon Start Dashboard
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            colors.accentCyan.copy(alpha = 0.11f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .padding(vertical = 14.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.accentCyan.copy(alpha = 0.12f))
                                    .border(hairline, colors.accentCyan.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "APON SMART BROWSER",
                                    style = JoyaTextStyles.bodyLight.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = colors.accentCyan
                                )
                            }

                            Text(
                                text = stringResource(R.string.browser_start_headline),
                                style = JoyaTextStyles.rowTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                                color = colors.foreground,
                                textAlign = TextAlign.Center
                            )

                            // Start-Page Google Search Box
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.065f))
                                    .border(hairline, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                SearchMagnifierIcon(
                                    color = colors.accentCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (dashSearchText.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.browser_url_hint),
                                            style = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp),
                                            color = colors.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = dashSearchText,
                                        onValueChange = { dashSearchText = it },
                                        textStyle = JoyaTextStyles.bodyLight.copy(fontSize = 13.sp, color = colors.foreground),
                                        cursorBrush = SolidColor(colors.accentCyan),
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                val q = dashSearchText.trim()
                                                if (q.isNotEmpty()) {
                                                    activeBridge.navigateByUser(q)
                                                    dashSearchText = ""
                                                }
                                            }
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple)))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button
                                        ) {
                                            val q = dashSearchText.trim()
                                            if (q.isNotEmpty()) {
                                                activeBridge.navigateByUser(q)
                                                dashSearchText = ""
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "খুঁজুন",
                                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                        color = Color(0xFF040711)
                                    )
                                }
                            }

                            // Trending Bangla Quick Search Chips
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(
                                    "আজকের খবর" to "আজকের গুরুত্বপূর্ণ খবর",
                                    "ঢাকার আবহাওয়া" to "ঢাকা আবহাওয়া আজ",
                                    "Apon AI GitHub" to "https://github.com/emranmofficials/JoyaAI"
                                ).forEach { (chipLabel, target) ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White.copy(alpha = 0.05f))
                                            .border(hairline, Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                role = Role.Button
                                            ) { activeBridge.navigateByUser(target) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = chipLabel,
                                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp),
                                            color = Color(0xFFCBD5E1)
                                        )
                                    }
                                }
                            }
                        }

                        // 4-Column Quick Site Squircle Grid
                        Text(
                            text = stringResource(R.string.browser_quick_sites),
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = colors.secondary,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            quickSites.forEach { site ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button
                                        ) { activeBridge.navigateByUser(site.url) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(Color.White.copy(alpha = 0.055f))
                                            .border(hairline, Color.White.copy(alpha = 0.11f), RoundedCornerShape(18.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = site.badge,
                                            style = JoyaTextStyles.rowTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold),
                                            color = site.accent
                                        )
                                    }
                                    Text(
                                        text = site.label,
                                        style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp),
                                        color = Color(0xFFE2E8F0),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // 2x2 Popular Bangla Portal Cards
                        Text(
                            text = stringResource(R.string.browser_bangla_portals),
                            style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = colors.secondary,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            banglaPortals.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    pair.forEach { portal ->
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.06f),
                                                            Color.White.copy(alpha = 0.025f)
                                                        )
                                                    )
                                                )
                                                .border(hairline, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    role = Role.Button
                                                ) { activeBridge.navigateByUser(portal.url) }
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = portal.tag,
                                                style = JoyaTextStyles.bodyLight.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                                color = portal.accent
                                            )
                                            Text(
                                                text = portal.title,
                                                style = JoyaTextStyles.rowTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                                color = colors.foreground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = portal.subtitle,
                                                style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                                                color = colors.secondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Persistent Live Multi-Tab Android WebView
                    key(pageState.activeTabId) {
                        AndroidView(
                            factory = { ctx ->
                                val wv = activeBridge.obtainWebView(ctx, pageState.activeTabId)
                                (wv.parent as? ViewGroup)?.removeView(wv)
                                wv
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Slim top progress indicator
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

            // Floating Apon AI Bar (visible smoothly above bottom URL dock)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colors.accentCyan.copy(alpha = 0.28f),
                                    colors.accentPurple.copy(alpha = 0.28f)
                                )
                            )
                        )
                        .border(hairline, colors.accentCyan.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) { sendPageAiPrompt("summary") }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SparkleVectorIcon(color = colors.accentCyan, modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.browser_summarize_btn),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0E1422).copy(alpha = 0.90f))
                        .border(hairline, colors.accentCyan.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) { sendPageAiPrompt("translate") }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.browser_translate_btn),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0E1422).copy(alpha = 0.90f))
                        .border(hairline, colors.accentCyan.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) { sendPageAiPrompt("speak") }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.browser_speak_btn),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.foreground
                    )
                }
            }

            // Safari / Arc-Style Bottom Glass Address & Control Capsule
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0E121E).copy(alpha = 0.92f))
                    .border(hairline, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Bottom URL Capsule
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(hairline, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LockVectorIcon(
                        secure = pageState.url.startsWith("https://"),
                        color = if (pageState.url.startsWith("https://")) colors.accentEmerald else colors.accentCyan,
                        modifier = Modifier.size(13.dp)
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        if (bottomOmniboxText.isEmpty()) {
                            Text(
                                text = if (pageState.isStartPage) "Apon Start · সার্চ বা URL লিখুন" else stringResource(R.string.browser_url_hint),
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 12.5.sp),
                                color = colors.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        BasicTextField(
                            value = bottomOmniboxText,
                            onValueChange = { bottomOmniboxText = it },
                            textStyle = TextStyle(
                                fontSize = 12.5.sp,
                                color = colors.foreground
                            ),
                            cursorBrush = SolidColor(colors.accentCyan),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val q = bottomOmniboxText.trim()
                                    if (q.isNotEmpty()) {
                                        activeBridge.navigateByUser(q)
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val reloadCd = stringResource(R.string.browser_reload_cd)
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(
                                enabled = !pageState.isStartPage,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { activeBridge.reloadOrStopByUser() }
                            .semantics { contentDescription = reloadCd },
                        contentAlignment = Alignment.Center
                    ) {
                        ReloadVectorIcon(
                            isLoading = pageState.isLoading,
                            color = if (pageState.isStartPage) colors.mutedControl else colors.accentCyan,
                            modifier = Modifier.size(13.5.dp)
                        )
                    }
                }

                // Bottom 5 Vector Controls: Back | Forward | Home | Tabs [N] | More
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val backCd = stringResource(R.string.browser_back_cd)
                    val backEnabled = !pageState.isStartPage || pageState.canGoBack
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                enabled = backEnabled,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { activeBridge.goBackByUser() }
                            .semantics { contentDescription = backCd },
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronIcon(
                            left = true,
                            color = if (backEnabled) colors.foreground else colors.mutedControl,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    val fwdCd = stringResource(R.string.browser_forward_cd)
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                enabled = pageState.canGoForward,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { activeBridge.goForwardByUser() }
                            .semantics { contentDescription = fwdCd },
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronIcon(
                            left = false,
                            color = if (pageState.canGoForward) colors.foreground else colors.mutedControl,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    val homeCd = stringResource(R.string.browser_home_cd)
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (pageState.isStartPage) colors.accentCyan.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { activeBridge.goHomeStart() }
                            .semantics { contentDescription = homeCd },
                        contentAlignment = Alignment.Center
                    ) {
                        HomeVectorIcon(
                            color = if (pageState.isStartPage) colors.accentCyan else colors.foreground,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    val tabsCd = stringResource(R.string.browser_tabs_cd)
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) {
                                showMoreMenu = false
                                showTabsSheet = true
                            }
                            .semantics { contentDescription = tabsCd },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .border(1.6.dp, colors.foreground, RoundedCornerShape(7.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${pageState.tabs.size}",
                                style = JoyaTextStyles.bodyLight.copy(fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold),
                                color = colors.foreground
                            )
                        }
                    }

                    val moreCd = stringResource(R.string.browser_more_cd)
                    Box(
                        modifier = Modifier
                            .size(width = 44.dp, height = 30.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (showMoreMenu) colors.accentCyan.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button
                            ) { showMoreMenu = !showMoreMenu }
                            .semantics { contentDescription = moreCd },
                        contentAlignment = Alignment.Center
                    ) {
                        MoreDotsIcon(
                            color = if (showMoreMenu) colors.accentCyan else colors.foreground,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // More Popover Menu (Desktop mode, Copy/Share Link, New Tab)
        AnimatedVisibility(
            visible = showMoreMenu,
            enter = fadeIn(tween(150)) + slideInVertically { it / 3 },
            exit = fadeOut(tween(120)) + slideOutVertically { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 104.dp)
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0F1422).copy(alpha = 0.97f))
                    .border(hairline, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            val next = !pageState.desktopMode
                            activeBridge.setDesktopMode(next)
                            showMoreMenu = false
                            onShowMessage(if (next) "ডেস্কটপ মোড চালু" else "মোবাইল মোড চালু")
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.browser_desktop_mode),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                        color = colors.foreground
                    )
                    Text(
                        text = if (pageState.desktopMode) "ON" else "OFF",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        color = if (pageState.desktopMode) colors.accentCyan else colors.secondary
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            val urlToCopy = pageState.url.ifBlank { "https://www.google.com" }
                            clipboard.setText(AnnotatedString(urlToCopy))
                            showMoreMenu = false
                            onShowMessage("লিংক কপি হয়েছে")
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = stringResource(R.string.browser_share_link),
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                        color = colors.foreground
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button
                        ) {
                            activeBridge.openNewTab()
                            showMoreMenu = false
                            onShowMessage("নতুন ট্যাব খোলা হয়েছে")
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "+ ${stringResource(R.string.browser_new_tab)}",
                        style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.accentCyan
                    )
                }
            }
        }

        // Multi-Tab Switcher Sheet
        AnimatedVisibility(
            visible = showTabsSheet,
            enter = fadeIn(tween(160)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically { it / 2 },
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF020409).copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showTabsSheet = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .background(Color(0xFF0D111D).copy(alpha = 0.98f))
                        .border(
                            hairline,
                            colors.accentCyan.copy(alpha = 0.30f),
                            RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.browser_tabs_title),
                            style = JoyaTextStyles.rowTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            color = colors.foreground
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Brush.linearGradient(listOf(colors.accentCyan, colors.accentPurple)))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        activeBridge.openNewTab()
                                        showTabsSheet = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "+ ${stringResource(R.string.browser_new_tab)}",
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = Color(0xFF040711)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button
                                    ) { showTabsSheet = false }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "বন্ধ",
                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 11.sp),
                                    color = colors.foreground
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pageState.tabs.chunked(2).forEach { rowTabs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                rowTabs.forEach { tab ->
                                    val current = tab.id == pageState.activeTabId
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (current) colors.accentCyan.copy(alpha = 0.10f)
                                                else Color.White.copy(alpha = 0.05f)
                                            )
                                            .border(
                                                hairline,
                                                if (current) colors.accentCyan else colors.cardBorder,
                                                RoundedCornerShape(16.dp)
                                            )
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                role = Role.Button
                                            ) {
                                                activeBridge.switchTab(tab.id)
                                                showTabsSheet = false
                                            }
                                            .padding(11.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (tab.isStartPage) "START" else "WEB",
                                                style = JoyaTextStyles.bodyLight.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                                                color = colors.accentCyan
                                            )
                                            if (pageState.tabs.size > 1) {
                                                Text(
                                                    text = "✕",
                                                    style = JoyaTextStyles.bodyLight.copy(fontSize = 12.sp),
                                                    color = colors.secondary,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null,
                                                            role = Role.Button
                                                        ) { activeBridge.closeTab(tab.id) }
                                                        .padding(horizontal = 4.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = tab.title,
                                            style = JoyaTextStyles.rowTitle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                                            color = colors.foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = tab.url.ifBlank { "নতুন ট্যাব ড্যাশবোর্ড" },
                                            style = JoyaTextStyles.bodyLight.copy(fontSize = 10.sp),
                                            color = colors.secondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (rowTabs.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchMagnifierIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.8.dp.toPx()
        val r = size.minDimension * 0.34f
        val cx = size.width * 0.42f
        val cy = size.height * 0.42f
        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(width = stroke))
        drawLine(
            color = color,
            start = Offset(cx + r * 0.72f, cy + r * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SparkleVectorIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.06f)
            lineTo(w * 0.62f, h * 0.38f)
            lineTo(w * 0.94f, h * 0.5f)
            lineTo(w * 0.62f, h * 0.62f)
            lineTo(w * 0.5f, h * 0.94f)
            lineTo(w * 0.38f, h * 0.62f)
            lineTo(w * 0.06f, h * 0.5f)
            lineTo(w * 0.38f, h * 0.38f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
private fun LockVectorIcon(secure: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.16f, h * 0.44f),
            size = Size(w * 0.68f, h * 0.48f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = Stroke(width = stroke)
        )
        drawArc(
            color = color,
            startAngle = if (secure) 180f else 200f,
            sweepAngle = if (secure) 180f else 140f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, h * 0.12f),
            size = Size(w * 0.44f, h * 0.48f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun ReloadVectorIcon(isLoading: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.7.dp.toPx()
        if (isLoading) {
            drawLine(color, Offset(size.width * 0.2f, size.height * 0.2f), Offset(size.width * 0.8f, size.height * 0.8f), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width * 0.8f, size.height * 0.2f), Offset(size.width * 0.2f, size.height * 0.8f), stroke, StrokeCap.Round)
        } else {
            drawArc(
                color = color,
                startAngle = -35f,
                sweepAngle = 290f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun ChevronIcon(left: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (left) {
                moveTo(w * 0.68f, h * 0.14f)
                lineTo(w * 0.28f, h * 0.50f)
                lineTo(w * 0.68f, h * 0.86f)
            } else {
                moveTo(w * 0.32f, h * 0.14f)
                lineTo(w * 0.72f, h * 0.50f)
                lineTo(w * 0.32f, h * 0.86f)
            }
        }
        drawPath(path, color = color, style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun HomeVectorIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.12f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.88f, h * 0.48f)
            lineTo(w * 0.88f, h * 0.88f)
            lineTo(w * 0.12f, h * 0.88f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = stroke, join = StrokeJoin.Round))
    }
}

@Composable
private fun MoreDotsIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val r = 1.8.dp.toPx()
        val cy = size.height * 0.5f
        drawCircle(color, r, Offset(size.width * 0.20f, cy))
        drawCircle(color, r, Offset(size.width * 0.50f, cy))
        drawCircle(color, r, Offset(size.width * 0.80f, cy))
    }
}
