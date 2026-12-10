package com.aaaa0ggmc.campusledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.ThemeMode
import com.aaaa0ggmc.campusledger.ui.components.BottomBar
import com.aaaa0ggmc.campusledger.ui.components.LText
import com.aaaa0ggmc.campusledger.ui.components.Tab
import com.aaaa0ggmc.campusledger.ui.screens.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import com.aaaa0ggmc.campusledger.ui.theme.LedgerTheme

@Composable
fun App() {
    val themeMode by AppGraph.themeMode.collectAsState()
    val ready by AppGraph.ready.collectAsState()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    LedgerTheme(dark = dark) {
        if (!ready) {
            Box(Modifier.fillMaxSize().background(LT.c.paper), contentAlignment = Alignment.Center) {
                LText("CampusLedger", 24, serif = true, color = LT.c.inkSoft)
            }
            return@LedgerTheme
        }
        var tab by remember { mutableStateOf(Tab.ENTRY) } // 默认落在「记」
        Column(Modifier.fillMaxSize().background(LT.c.paper)) {
            Box(Modifier.weight(1f)) {
                when (tab) {
                    Tab.LEDGER -> LedgerScreen()
                    Tab.ENTRY -> EntryScreen(onSaved = {})
                    Tab.IMPORT -> ImportScreen()
                    Tab.ME -> MeScreen()
                }
            }
            BottomBar(tab) { tab = it }
        }
    }
}
