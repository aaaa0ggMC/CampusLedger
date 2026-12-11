package com.aaaa0ggmc.campusledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.ThemeMode
import com.aaaa0ggmc.campusledger.ui.components.BottomBar
import com.aaaa0ggmc.campusledger.ui.components.BrandLogo
import com.aaaa0ggmc.campusledger.ui.components.Gap
import com.aaaa0ggmc.campusledger.ui.components.GlassCard
import com.aaaa0ggmc.campusledger.ui.components.GlassToastHost
import com.aaaa0ggmc.campusledger.ui.components.GlassToastState
import com.aaaa0ggmc.campusledger.ui.components.LText
import com.aaaa0ggmc.campusledger.ui.components.LocalBackdropHaze
import com.aaaa0ggmc.campusledger.ui.components.LocalContentHaze
import com.aaaa0ggmc.campusledger.ui.components.LocalToast
import com.aaaa0ggmc.campusledger.ui.components.ScenicBackdrop
import com.aaaa0ggmc.campusledger.ui.components.Tab
import com.aaaa0ggmc.campusledger.ui.screens.*
import com.aaaa0ggmc.campusledger.ui.theme.LedgerTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

private enum class SubPage { IMPORT, LEDGERS, RATES, AI_SETTINGS, AGENT, MANUAL }

@Composable
fun App(onThemeResolved: (Boolean) -> Unit = {}) {
    val themeMode by AppGraph.themeMode.collectAsState()
    val ready by AppGraph.ready.collectAsState()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    LaunchedEffect(dark) { onThemeResolved(dark) }

    LedgerTheme(dark = dark) {
        val scope = rememberCoroutineScope()
        val pagerState = rememberPagerState(initialPage = Tab.ENTRY.ordinal) { Tab.entries.size }
        var subPage by remember { mutableStateOf<SubPage?>(null) }
        val inSubPage = subPage != null

        BackHandler(enabled = inSubPage) {
            subPage = null
        }

        val backdropHaze = remember { HazeState() }
        val contentHaze = remember { HazeState() }
        val toastState = remember { GlassToastState() }

        // 二级卷轴展开时，底层主卷轴带平滑视差左移
        val mainParallax by animateFloatAsState(
            targetValue = if (inSubPage) -0.22f else 0f,
            animationSpec = spring(dampingRatio = 0.80f, stiffness = 320f),
            label = "mainParallax",
        )
        val mainAlpha by animateFloatAsState(
            targetValue = if (inSubPage) 0f else 1f,
            animationSpec = tween(220),
            label = "mainAlpha",
        )

        CompositionLocalProvider(
            LocalBackdropHaze provides backdropHaze,
            LocalContentHaze provides contentHaze,
            LocalToast provides toastState,
        ) {
            Box(Modifier.fillMaxSize()) {
                // 主视口层（风景 + 页面卷轴）作为悬浮底栏的实时毛玻璃源
                Box(Modifier.fillMaxSize().hazeSource(contentHaze)) {
                    Box(Modifier.fillMaxSize().hazeSource(backdropHaze)) {
                        ScenicBackdrop(dark = dark, blurRadius = if (inSubPage) 8.dp else 0.dp)
                    }

                    Crossfade(targetState = ready, animationSpec = tween(360), label = "appReady") { isReady ->
                        if (!isReady) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                GlassCard(
                                    corner = 32.dp,
                                    strong = true,
                                    contentPadding = PaddingValues(horizontal = 36.dp, vertical = 30.dp),
                                ) {
                                    BrandLogo(
                                        size = 76.dp,
                                        corner = 22.dp,
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    )
                                    Gap(14.dp)
                                    LText(
                                        "CampusLedger",
                                        24,
                                        FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    )
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                // 三大主页面常驻连续横向卷轴：支持跟手左右滑动与点击丝滑滚动，切换零重载零卡顿
                                HorizontalPager(
                                    state = pagerState,
                                    beyondViewportPageCount = 4,
                                    userScrollEnabled = !inSubPage,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            translationX = size.width * mainParallax
                                            alpha = mainAlpha
                                        },
                                ) { page ->
                                    val pageOffset = kotlin.math.abs(
                                        (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction,
                                    ).coerceIn(0f, 1f)
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                // 滑动中轻微果冻呼吸缩放，落位恢复 1.0
                                                val s = 1f - 0.03f * pageOffset
                                                scaleX = s
                                                scaleY = 1f + 0.015f * pageOffset
                                            },
                                    ) {
                                        when (Tab.entries[page]) {
                                            Tab.LEDGER -> LedgerScreen()
                                            Tab.ENTRY -> EntryScreen(onSaved = {})
                                            Tab.SUBS -> SubscriptionsScreen()
                                            Tab.AI -> AiChatScreen(onOpenSettings = { subPage = SubPage.AI_SETTINGS })
                                            Tab.ME -> MeScreen(
                                                onOpenImport = { subPage = SubPage.IMPORT },
                                                onOpenLedgers = { subPage = SubPage.LEDGERS },
                                                onOpenRates = { subPage = SubPage.RATES },
                                                onOpenAiSettings = { subPage = SubPage.AI_SETTINGS },
                                                onOpenAgent = { subPage = SubPage.AGENT },
                                                onOpenManual = { subPage = SubPage.MANUAL },
                                            )
                                        }
                                    }
                                }

                                // 所有二级设置页统一采用右侧整页卷轴推入/收回
                                val subEnter = slideInHorizontally(spring(dampingRatio = 0.78f, stiffness = 320f)) { it }
                                val subExit = slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 380f)) { it }

                                AnimatedVisibility(visible = subPage == SubPage.IMPORT, enter = subEnter, exit = subExit) {
                                    ImportScreen(onBack = { subPage = null })
                                }
                                AnimatedVisibility(visible = subPage == SubPage.LEDGERS, enter = subEnter, exit = subExit) {
                                    LedgersScreen(onBack = { subPage = null })
                                }
                                AnimatedVisibility(visible = subPage == SubPage.RATES, enter = subEnter, exit = subExit) {
                                    RatesScreen(onBack = { subPage = null })
                                }
                                AnimatedVisibility(visible = subPage == SubPage.AI_SETTINGS, enter = subEnter, exit = subExit) {
                                    AiSettingsScreen(onBack = { subPage = null })
                                }
                                AnimatedVisibility(visible = subPage == SubPage.AGENT, enter = subEnter, exit = subExit) {
                                    AgentPrivacyScreen(onBack = { subPage = null })
                                }
                                AnimatedVisibility(visible = subPage == SubPage.MANUAL, enter = subEnter, exit = subExit) {
                                    ManualScreen(onBack = { subPage = null })
                                }
                            }
                        }
                    }
                }

                // 悬浮真毛玻璃胶囊底栏（实时绑定卷轴滚动进度）
                AnimatedVisibility(
                    visible = ready && !inSubPage,
                    enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                    exit = slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(160)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    val continuousPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    BottomBar(
                        current = Tab.entries[pagerState.currentPage],
                        scrollPosition = continuousPos,
                        onSelect = { target ->
                            scope.launch {
                                val dist = kotlin.math.abs(target.ordinal - pagerState.currentPage).coerceAtLeast(1)
                                val (damping, stiffness) = when (dist) {
                                    1 -> 0.80f to 480f
                                    2 -> 0.82f to 310f
                                    3 -> 0.84f to 220f
                                    else -> 0.85f to 175f
                                }
                                val spec = spring<Float>(dampingRatio = damping, stiffness = stiffness)
                                val info = pagerState.layoutInfo
                                val stepPx = (info.pageSize + info.pageSpacing).toFloat()
                                // 用 animateScrollBy 连续滚过所有中间页，彻底绕过 animateScrollToPage 跨 >=3 页时的内部瞬移裁剪
                                if (dist >= 3 && stepPx > 0f) {
                                    val deltaPages = target.ordinal - (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    pagerState.animateScrollBy(deltaPages * stepPx, spec)
                                    pagerState.scrollToPage(target.ordinal)
                                } else {
                                    pagerState.animateScrollToPage(page = target.ordinal, animationSpec = spec)
                                }
                            }
                        },
                    )
                }

                // 全局顶部毛玻璃 Toast（零布局偏移）
                GlassToastHost(
                    state = toastState,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }
}
