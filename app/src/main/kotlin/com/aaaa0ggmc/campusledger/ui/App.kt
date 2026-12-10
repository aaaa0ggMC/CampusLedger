package com.aaaa0ggmc.campusledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.aaaa0ggmc.campusledger.ui.components.BottomBar
import com.aaaa0ggmc.campusledger.ui.components.Tab
import com.aaaa0ggmc.campusledger.ui.screens.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import com.aaaa0ggmc.campusledger.ui.theme.LedgerTheme

@Composable
fun App() = LedgerTheme {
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
