package com.utilityapps.pdfx.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Tools tab: every tool grouped by category with search. Placeholder until the redesign lands. */
@Composable
fun ToolsScreen(tools: List<ToolItem>, onTool: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) { Text("Tools") }
}
