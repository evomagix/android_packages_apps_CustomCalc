/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

class CustomCalcActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CustomCalcTheme {
                CustomCalcApp()
            }
        }
    }
}

@Composable
private fun CustomCalcTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val amoled = remember(dark) {
        dark && runCatching {
            Settings.Secure.getIntForUser(
                context.contentResolver, "custom_monet_amoled_black", 0, UserHandle.USER_CURRENT
            ) == 1
        }.getOrDefault(false)
    }
    val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = if (amoled) {
        base.copy(background = Color.Black, surface = Color.Black, surfaceContainer = Color(0xFF111114))
    } else base
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomCalcApp() {
    val isEs = remember { Locale.getDefault().language.equals("es", ignoreCase = true) }
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.Calculate, null) },
                    label = { Text(if (isEs) "Calculadora" else "Calculator") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.SwapHoriz, null) },
                    label = { Text(if (isEs) "Conversor" else "Converter") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            if (tab == 0) CalculatorScreen(isEs) else UnitConverterScreen(isEs)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalculatorScreen(isEs: Boolean) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { context.getSharedPreferences("calc_history", Context.MODE_PRIVATE) }

    var expr by remember { mutableStateOf("") }
    var scientific by remember { mutableStateOf(false) }
    var useDeg by remember { mutableStateOf(true) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember {
        mutableStateOf(
            prefs.getString("items", "").orEmpty().split("\n").filter { it.contains("=") }
        )
    }

    val preview = remember(expr, useDeg) {
        MathEvaluator.evaluate(expr, useDeg)?.let { MathEvaluator.formatResult(it) } ?: ""
    }

    fun append(token: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        expr += token
    }

    fun evaluateNow() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val res = MathEvaluator.evaluate(expr, useDeg) ?: return
        val formatted = MathEvaluator.formatResult(res)
        val record = "$expr = $formatted"
        val nextHist = (listOf(record) + history).take(50)
        history = nextHist
        prefs.edit().putString("items", nextHist.joinToString("\n")).apply()
        expr = formatted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEs) "Calculadora" else "Calculator", fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (scientific) {
                        TextButton(onClick = { useDeg = !useDeg }) {
                            Text(if (useDeg) "DEG" else "RAD", fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { scientific = !scientific }) {
                        Icon(Icons.Rounded.Science, contentDescription = null)
                    }
                    IconButton(onClick = { showHistory = true }) {
                        Icon(Icons.Rounded.History, contentDescription = null)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(22.dp),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = expr.ifEmpty { "0" },
                        fontSize = if (expr.length > 14) 30.sp else 44.sp,
                        lineHeight = 48.sp,
                        fontWeight = FontWeight.Light,
                        textAlign = TextAlign.End,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = preview,
                        fontSize = 24.sp,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            AnimatedVisibility(visible = scientific) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val sciRows = listOf(
                        listOf("sin(" to "sin", "cos(" to "cos", "tan(" to "tan", "π" to "π", "e" to "e"),
                        listOf("ln(" to "ln", "log(" to "log", "√(" to "√", "^" to "^", "!" to "!")
                    )
                    sciRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (tok, lbl) ->
                                Surface(
                                    onClick = { append(tok) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.weight(1f).height(44.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(lbl, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            val rows = listOf(
                listOf("AC", "()", "%", "÷"),
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+"),
                listOf("0", ".", "DEL", "="),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { key ->
                            val bg = when (key) {
                                "=" -> MaterialTheme.colorScheme.primary
                                "AC" -> MaterialTheme.colorScheme.tertiaryContainer
                                "÷", "×", "−", "+", "%", "()" -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                            val fg = when (key) {
                                "=" -> MaterialTheme.colorScheme.onPrimary
                                "AC" -> MaterialTheme.colorScheme.onTertiaryContainer
                                "÷", "×", "−", "+", "%", "()" -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            Surface(
                                onClick = {
                                    when (key) {
                                        "AC" -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); expr = "" }
                                        "DEL" -> { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (expr.isNotEmpty()) expr = expr.dropLast(1) }
                                        "=" -> evaluateNow()
                                        "()" -> {
                                            val open = expr.count { it == '(' }
                                            val close = expr.count { it == ')' }
                                            append(if (open > close && expr.lastOrNull()?.let { it.isDigit() || it == ')' || it == 'π' } == true) ")" else "(")
                                        }
                                        else -> append(key)
                                    }
                                },
                                shape = CircleShape,
                                color = bg,
                                modifier = Modifier.weight(1f).height(66.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (key == "DEL") {
                                        Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null, tint = fg)
                                    } else {
                                        Text(key, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = fg)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isEs) "Historial" else "History")
                    if (history.isNotEmpty()) {
                        IconButton(onClick = {
                            history = emptyList()
                            prefs.edit().remove("items").apply()
                        }) { Icon(Icons.Rounded.DeleteSweep, null) }
                    }
                }
            },
            text = {
                if (history.isEmpty()) {
                    Text(if (isEs) "Sin operaciones recientes." else "No recent calculations.")
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(history) { item ->
                            Text(
                                text = item,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val res = item.substringAfterLast("=").trim()
                                        if (res.isNotEmpty()) expr = res
                                        showHistory = false
                                    }
                                    .padding(vertical = 10.dp),
                                fontSize = 16.sp
                            )
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) { Text("OK") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitConverterScreen(isEs: Boolean) {
    var catIdx by remember { mutableIntStateOf(0) }
    val cat = UnitConverterCatalog.categories[catIdx]
    var fromIdx by remember(catIdx) { mutableIntStateOf(0) }
    var toIdx by remember(catIdx) { mutableIntStateOf(if (cat.units.size > 1) 1 else 0) }
    var inputStr by remember { mutableStateOf("1") }

    val converted = remember(catIdx, fromIdx, toIdx, inputStr) {
        val v = inputStr.toDoubleOrNull() ?: return@remember "—"
        val base = cat.units[fromIdx].toBase(v)
        MathEvaluator.formatResult(cat.units[toIdx].fromBase(base))
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(if (isEs) "Conversor de unidades" else "Unit Converter", fontWeight = FontWeight.SemiBold) })
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UnitConverterCatalog.categories.forEachIndexed { idx, c ->
                    FilterChip(
                        selected = catIdx == idx,
                        onClick = { catIdx = idx },
                        label = { Text(if (isEs) c.nameEs else c.nameEn) }
                    )
                }
            }

            OutlinedTextField(
                value = inputStr,
                onValueChange = { inputStr = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("${if (isEs) "Valor en" else "Value in"} ${cat.units[fromIdx].label}") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cat.units.forEachIndexed { i, u ->
                    FilterChip(selected = fromIdx == i, onClick = { fromIdx = i }, label = { Text(u.label) })
                }
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "$converted ${cat.units[toIdx].label}",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cat.units.forEachIndexed { i, u ->
                    FilterChip(selected = toIdx == i, onClick = { toIdx = i }, label = { Text(u.label) })
                }
            }
        }
    }
}
