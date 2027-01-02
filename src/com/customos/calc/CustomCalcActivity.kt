/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.calc

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class VaultSession {
    CLOSED,
    SETUP,
    UNLOCKED,
}

class CustomCalcActivity : ComponentActivity() {
    private var incomingExpression by mutableStateOf<String?>(null)
    private var incomingNonce by mutableIntStateOf(0)
    private var vaultSession by mutableStateOf(VaultSession.CLOSED)
    private lateinit var vaultStore: StealthVaultStore

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                lockVaultOnPause()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vaultStore = StealthVaultStore(applicationContext)
        registerReceiver(
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            Context.RECEIVER_NOT_EXPORTED,
        )
        if (savedInstanceState == null) {
            handleProcessTextIntent(intent)
        }
        setContent {
            CustomCalcTheme {
                CustomCalcApp(
                    incomingExpression = incomingExpression,
                    incomingNonce = incomingNonce,
                    onConsumeIncoming = { incomingExpression = null },
                    vaultStore = vaultStore,
                    vaultSession = vaultSession,
                    onTryVaultTrigger = ::tryVaultTrigger,
                    onLongHoldEquals = ::handleEqualsLongHold,
                    onVaultSetupComplete = { openVaultUnlocked() },
                    onCloseVault = ::closeVaultInApp,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (vaultSession == VaultSession.CLOSED) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    override fun onPause() {
        lockVaultOnPause()
        super.onPause()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        super.onDestroy()
    }

    private fun openVaultSetup() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vaultSession = VaultSession.SETUP
    }

    private fun openVaultUnlocked() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vaultSession = VaultSession.UNLOCKED
    }

    private fun closeVaultInApp() {
        vaultSession = VaultSession.CLOSED
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun lockVaultOnPause() {
        if (vaultSession != VaultSession.CLOSED) {
            // Keep FLAG_SECURE through the pause transition so Recents never snapshots the vault.
            vaultSession = VaultSession.CLOSED
        }
    }

    private fun tryVaultTrigger(candidate: String): Boolean {
        if (!vaultStore.isPinConfigured()) {
            if (candidate == StealthVaultStore.DEFAULT_SETUP_CODE) {
                openVaultSetup()
                return true
            }
            return false
        }
        if (vaultStore.verifyPin(candidate)) {
            openVaultUnlocked()
            return true
        }
        return false
    }

    private fun handleEqualsLongHold(): Boolean {
        if (!vaultStore.isPinConfigured()) {
            openVaultSetup()
            return true
        }
        return false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleProcessTextIntent(intent)
    }

    private fun handleProcessTextIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_PROCESS_TEXT) return
        val raw = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString() ?: return
        val sanitized = sanitizeProcessTextExpression(raw)
        if (sanitized.isNotEmpty()) {
            incomingExpression = sanitized
            incomingNonce++
        }
    }
}

private fun sanitizeProcessTextExpression(raw: String): String {
    val decimalNormalized = normalizeNumericSeparators(raw)
    return decimalNormalized
        .replace(Regex("[€$£¥₹₩]"), "")
        .replace(Regex("\\s+"), "")
        .trimEnd('=')
        .replace(Regex("(?<=\\d|[)\\]πe%!])[xX](?=[\\d(.+\\-−πe√a-zA-Z])"), "×")
        .replace(Regex("(?<=\\d)[eE](?=[+\\-]?\\d)"), "E")
        .replace('*', '×')
        .replace('·', '×')
        .replace('•', '×')
        .replace('/', '÷')
        .replace(':', '÷')
        .replace(Regex("(?<!E)[\\-–—]"), "−")
}

private val NUMBER_TOKEN_REGEX = Regex("\\d[\\d.,]*")

private fun normalizeNumericSeparators(input: String): String =
    NUMBER_TOKEN_REGEX.replace(input) { match ->
        val token = match.value
        val hasComma = ',' in token
        val hasDot = '.' in token
        when {
            hasComma && hasDot -> {
                if (token.lastIndexOf(',') > token.lastIndexOf('.')) {
                    // European style: 1.234,56 -> 1234.56
                    token.replace(".", "").replace(',', '.')
                } else {
                    // US style: 1,234.56 -> 1234.56
                    token.replace(",", "")
                }
            }
            hasComma -> {
                val parts = token.split(',')
                if (parts.size > 2 && parts.drop(1).all { it.length == 3 }) {
                    token.replace(",", "")
                } else {
                    token.replace(',', '.')
                }
            }
            hasDot -> {
                val parts = token.split('.')
                if (parts.size > 2 && parts.drop(1).all { it.length == 3 }) {
                    token.replace(".", "")
                } else {
                    token
                }
            }
            else -> token
        }
    }

private fun copyToClipboard(context: Context, text: String) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("CustomCalc", text))
    Toast.makeText(context, context.getString(R.string.copied_to_clipboard), Toast.LENGTH_SHORT).show()
}

private fun EvalError.toMessageRes(): Int = when (this) {
    EvalError.DIVIDE_BY_ZERO -> R.string.error_divide_by_zero
    EvalError.DOMAIN -> R.string.error_domain
    EvalError.OVERFLOW -> R.string.error_overflow
    EvalError.SYNTAX -> R.string.error_syntax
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
private fun CustomCalcApp(
    incomingExpression: String? = null,
    incomingNonce: Int = 0,
    onConsumeIncoming: () -> Unit = {},
    vaultStore: StealthVaultStore,
    vaultSession: VaultSession = VaultSession.CLOSED,
    onTryVaultTrigger: (String) -> Boolean = { false },
    onLongHoldEquals: () -> Boolean = { false },
    onVaultSetupComplete: () -> Unit = {},
    onCloseVault: () -> Unit = {},
) {
    if (vaultSession == VaultSession.UNLOCKED) {
        StealthVaultScreen(
            store = vaultStore,
            onLock = onCloseVault,
        )
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(incomingNonce) {
        if (!incomingExpression.isNullOrEmpty()) {
            tab = 0
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Rounded.Calculate, null) },
                    label = { Text(stringResource(R.string.tab_calculator)) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Rounded.SwapHoriz, null) },
                    label = { Text(stringResource(R.string.tab_converter)) }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            if (tab == 0) {
                CalculatorScreen(
                    incomingExpression = incomingExpression,
                    incomingNonce = incomingNonce,
                    onConsumeIncoming = onConsumeIncoming,
                    onTryVaultTrigger = onTryVaultTrigger,
                    onLongHoldEquals = onLongHoldEquals,
                )
            } else {
                UnitConverterScreen()
            }
        }
    }

    if (vaultSession == VaultSession.SETUP) {
        VaultPinSetupDialog(
            isChangePin = false,
            onDismiss = onCloseVault,
            onPinConfirmed = { pin ->
                if (vaultStore.setupPin(pin)) {
                    onVaultSetupComplete()
                } else {
                    onCloseVault()
                }
            }
        )
    }
}

private val CONTINUE_TOKENS = setOf("+", "−", "×", "÷", "^", "%", "!", "^2", "^(-1)")
private const val VAULT_LONG_HOLD_MS = 1500L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalculatorScreen(
    incomingExpression: String? = null,
    incomingNonce: Int = 0,
    onConsumeIncoming: () -> Unit = {},
    onTryVaultTrigger: (String) -> Boolean = { false },
    onLongHoldEquals: () -> Boolean = { false },
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember { context.getSharedPreferences("calc_history", Context.MODE_PRIVATE) }

    var expr by rememberSaveable { mutableStateOf("") }
    var justEvaluated by rememberSaveable { mutableStateOf(false) }
    var explicitError by rememberSaveable { mutableStateOf<EvalError?>(null) }
    var scientific by rememberSaveable { mutableStateOf(false) }
    var useDeg by rememberSaveable { mutableStateOf(true) }
    var showHistory by remember { mutableStateOf(false) }
    var history by remember {
        mutableStateOf(
            prefs.getString("items", "").orEmpty().split("\n").filter { it.contains("=") }
        )
    }

    val liveEval = remember(expr, useDeg) {
        MathEvaluator.evaluateDetailed(expr, useDeg)
    }
    val preview = remember(liveEval) {
        (liveEval as? EvalResult.Success)?.let { MathEvaluator.formatResult(it.value) } ?: ""
    }
    val displayedError: EvalError? = explicitError ?: (liveEval as? EvalResult.Error)?.error?.takeIf {
        it != EvalError.SYNTAX
    }
    val copyableText = preview.ifEmpty { expr.takeIf { it.isNotEmpty() && displayedError == null } ?: "" }

    fun append(token: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        explicitError = null
        if (justEvaluated) {
            if (token in CONTINUE_TOKENS) {
                expr += token
            } else {
                expr = if (token == ".") "0." else token
            }
            justEvaluated = false
        } else {
            expr += token
        }
    }

    fun toggleSign() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        explicitError = null
        expr = MathEvaluator.toggleSign(expr)
        justEvaluated = false
    }

    fun evaluateExpression(targetExpr: String) {
        if (targetExpr.isEmpty()) return
        when (val res = MathEvaluator.evaluateDetailed(targetExpr, useDeg)) {
            is EvalResult.Success -> {
                val formatted = MathEvaluator.formatResult(res.value)
                if (targetExpr != formatted) {
                    val record = "$targetExpr = $formatted"
                    val nextHist = (listOf(record) + history).take(50)
                    history = nextHist
                    prefs.edit().putString("items", nextHist.joinToString("\n")).apply()
                }
                expr = formatted
                justEvaluated = true
                explicitError = null
            }
            is EvalResult.Error -> {
                expr = targetExpr
                explicitError = res.error
                justEvaluated = false
            }
            null -> {
                expr = targetExpr
                explicitError = null
                justEvaluated = false
            }
        }
    }

    fun evaluateNow() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val trimmed = expr.trim()
        if (trimmed.isNotEmpty() && onTryVaultTrigger(trimmed)) {
            expr = ""
            justEvaluated = false
            explicitError = null
            return
        }
        evaluateExpression(expr)
    }

    val currentEvaluateNow by rememberUpdatedState { evaluateNow() }
    val currentLongHoldEquals by rememberUpdatedState {
        if (onLongHoldEquals()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            expr = ""
            justEvaluated = false
            explicitError = null
        }
    }

    LaunchedEffect(incomingNonce, incomingExpression) {
        val target = incomingExpression
        if (!target.isNullOrEmpty()) {
            onConsumeIncoming()
            evaluateExpression(target)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_calculator), fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (scientific) {
                        TextButton(onClick = { useDeg = !useDeg }) {
                            Text(if (useDeg) "DEG" else "RAD", fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { scientific = !scientific }) {
                        Icon(
                            Icons.Rounded.Science,
                            contentDescription = stringResource(R.string.scientific_toggle)
                        )
                    }
                    IconButton(onClick = { showHistory = true }) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = stringResource(R.string.history_title)
                        )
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
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val toggleSignDesc = stringResource(R.string.action_toggle_sign)
                        Surface(
                            onClick = { toggleSign() },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.semantics { contentDescription = toggleSignDesc }
                        ) {
                            Text(
                                text = "±",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }

                        if (copyableText.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    copyToClipboard(context, copyableText)
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy),
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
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
                        val statusText = displayedError?.let { stringResource(it.toMessageRes()) } ?: preview
                        Text(
                            text = statusText,
                            fontSize = if (displayedError != null) 18.sp else 24.sp,
                            color = if (displayedError != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = copyableText.isNotEmpty() && displayedError == null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    copyToClipboard(context, copyableText)
                                }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedVisibility(visible = scientific) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val sciRows = listOf(
                        listOf("sin(" to "sin", "cos(" to "cos", "tan(" to "tan", "π" to "π", "e" to "e"),
                        listOf("asin(" to "sin⁻¹", "acos(" to "cos⁻¹", "atan(" to "tan⁻¹", "ln(" to "ln", "log(" to "log"),
                        listOf("√(" to "√", "^" to "^", "!" to "!", "^2" to "x²", "^(-1)" to "1/x")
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
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(lbl, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                            if (key == "=") {
                                val interactionSource = remember { MutableInteractionSource() }
                                Surface(
                                    shape = CircleShape,
                                    color = bg,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(64.dp)
                                        .clip(CircleShape)
                                        .indication(interactionSource, LocalIndication.current)
                                        .semantics { role = Role.Button }
                                        .pointerInput(Unit) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val press = PressInteraction.Press(down.position)
                                                interactionSource.tryEmit(press)
                                                try {
                                                    val up = withTimeout(VAULT_LONG_HOLD_MS) {
                                                        waitForUpOrCancellation()
                                                    }
                                                    if (up != null) {
                                                        interactionSource.tryEmit(PressInteraction.Release(press))
                                                        currentEvaluateNow()
                                                    } else {
                                                        interactionSource.tryEmit(PressInteraction.Cancel(press))
                                                    }
                                                } catch (_: PointerEventTimeoutCancellationException) {
                                                    interactionSource.tryEmit(PressInteraction.Cancel(press))
                                                    currentLongHoldEquals()
                                                    waitForUpOrCancellation()
                                                }
                                            }
                                        }
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(key, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = fg)
                                    }
                                }
                            } else {
                                Surface(
                                    onClick = {
                                        when (key) {
                                            "AC" -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                expr = ""
                                                justEvaluated = false
                                                explicitError = null
                                            }
                                            "DEL" -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                explicitError = null
                                                justEvaluated = false
                                                if (expr.isNotEmpty()) expr = expr.dropLast(1)
                                            }
                                            "()" -> {
                                                if (justEvaluated) {
                                                    append("(")
                                                } else {
                                                    val open = expr.count { it == '(' }
                                                    val close = expr.count { it == ')' }
                                                    val canClose = expr.lastOrNull()?.let {
                                                        it.isDigit() || it == ')' || it == 'π' || it == 'e' || it == '%' || it == '!'
                                                    } == true
                                                    append(if (open > close && canClose) ")" else "(")
                                                }
                                            }
                                            else -> append(key)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = bg,
                                    modifier = Modifier.weight(1f).height(64.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (key == "DEL") {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Backspace,
                                                contentDescription = stringResource(R.string.action_backspace),
                                                tint = fg
                                            )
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
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.history_title))
                    if (history.isNotEmpty()) {
                        IconButton(onClick = {
                            history = emptyList()
                            prefs.edit().remove("items").apply()
                        }) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = stringResource(R.string.history_clear)
                            )
                        }
                    }
                }
            },
            text = {
                if (history.isEmpty()) {
                    Text(stringResource(R.string.history_empty))
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp)) {
                        items(history) { item ->
                            Text(
                                text = item,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val res = item.substringAfterLast("=").trim()
                                        if (res.isNotEmpty()) {
                                            expr = res
                                            justEvaluated = true
                                            explicitError = null
                                        }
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
                TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.ok)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnitConverterScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val categories = UnitConverterCatalog.categories
    val tipCategoryIdx = categories.size

    var catIdx by rememberSaveable { mutableIntStateOf(0) }
    var fromIdx by rememberSaveable { mutableIntStateOf(0) }
    var toIdx by rememberSaveable { mutableIntStateOf(1) }
    var inputStr by rememberSaveable { mutableStateOf("1") }

    // Tip calculator state
    var billStr by rememberSaveable { mutableStateOf("") }
    var tipPercentStr by rememberSaveable { mutableStateOf("15") }
    var splitCount by rememberSaveable { mutableIntStateOf(1) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.converter_title),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEachIndexed { idx, c ->
                    FilterChip(
                        selected = catIdx == idx,
                        onClick = {
                            if (catIdx != idx) {
                                catIdx = idx
                                fromIdx = 0
                                toIdx = if (c.units.size > 1) 1 else 0
                            }
                        },
                        label = { Text(stringResource(c.nameRes)) }
                    )
                }
                FilterChip(
                    selected = catIdx == tipCategoryIdx,
                    onClick = { catIdx = tipCategoryIdx },
                    label = { Text(stringResource(R.string.unit_tip)) }
                )
            }

            if (catIdx == tipCategoryIdx) {
                TipCalculatorContent(
                    billStr = billStr,
                    onBillChange = { billStr = it },
                    tipPercentStr = tipPercentStr,
                    onTipPercentChange = { tipPercentStr = it },
                    splitCount = splitCount,
                    onSplitChange = { splitCount = it.coerceIn(1, 99) },
                    onCopy = { text ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        copyToClipboard(context, text)
                    }
                )
            } else {
                val cat = categories[catIdx.coerceIn(0, categories.lastIndex)]
                val safeFrom = fromIdx.coerceIn(0, cat.units.lastIndex)
                val safeTo = toIdx.coerceIn(0, cat.units.lastIndex)

                val converted = remember(catIdx, safeFrom, safeTo, inputStr) {
                    val normalized = inputStr.replace("−", "-").replace(",", ".").trim()
                    val v = normalized.toDoubleOrNull() ?: return@remember null
                    val base = cat.units[safeFrom].toBase(v)
                    MathEvaluator.formatResult(cat.units[safeTo].fromBase(base))
                }

                OutlinedTextField(
                    value = inputStr,
                    onValueChange = { raw ->
                        val cleaned = raw.replace("−", "-").replace(",", ".")
                        val validMinus = cleaned.indexOf('-') <= 0 && cleaned.count { it == '-' } <= 1
                        val validDot = cleaned.count { it == '.' } <= 1
                        if (validMinus && validDot && cleaned.all { it.isDigit() || it == '.' || it == '-' }) {
                            inputStr = cleaned
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.converter_value_in, cat.units[safeFrom].label)) },
                    trailingIcon = {
                        val toggleSignDesc = stringResource(R.string.action_toggle_sign)
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                inputStr = when {
                                    inputStr.isEmpty() -> "-"
                                    inputStr.startsWith("-") -> inputStr.drop(1)
                                    else -> "-$inputStr"
                                }
                            },
                            modifier = Modifier.semantics { contentDescription = toggleSignDesc }
                        ) {
                            Text("±", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cat.units.forEachIndexed { i, u ->
                        FilterChip(
                            selected = safeFrom == i,
                            onClick = { fromIdx = i },
                            label = { Text(u.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val prevFrom = safeFrom
                            fromIdx = safeTo
                            toIdx = prevFrom
                        }
                    ) {
                        Icon(
                            Icons.Rounded.SwapVert,
                            contentDescription = stringResource(R.string.converter_swap_units)
                        )
                    }
                }

                Card(
                    onClick = {
                        converted?.let {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            copyToClipboard(context, it)
                        }
                    },
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${converted ?: "—"} ${cat.units[safeTo].label}",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (converted != null) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    copyToClipboard(context, converted)
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cat.units.forEachIndexed { i, u ->
                        FilterChip(
                            selected = safeTo == i,
                            onClick = { toIdx = i },
                            label = { Text(u.label) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TipCalculatorContent(
    billStr: String,
    onBillChange: (String) -> Unit,
    tipPercentStr: String,
    onTipPercentChange: (String) -> Unit,
    splitCount: Int,
    onSplitChange: (Int) -> Unit,
    onCopy: (String) -> Unit,
) {
    val presets = listOf(5, 10, 15, 18, 20, 25)
    val bill = billStr.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val tipPct = tipPercentStr.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val tipAmount = bill * tipPct / 100.0
    val total = bill + tipAmount
    val perPerson = total / splitCount

    val primaryCopyValue = MathEvaluator.formatCurrency(if (splitCount > 1) perPerson else total)

    OutlinedTextField(
        value = billStr,
        onValueChange = { raw ->
            val cleaned = raw.replace(",", ".")
            if (cleaned.count { it == '.' } <= 1 && cleaned.all { it.isDigit() || it == '.' }) onBillChange(cleaned)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(stringResource(R.string.tip_bill_amount)) },
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { pct ->
            FilterChip(
                selected = tipPercentStr == pct.toString(),
                onClick = { onTipPercentChange(pct.toString()) },
                label = { Text("$pct%") }
            )
        }
    }

    OutlinedTextField(
        value = tipPercentStr,
        onValueChange = { raw ->
            val cleaned = raw.replace(",", ".")
            if (cleaned.count { it == '.' } <= 1 && cleaned.all { it.isDigit() || it == '.' }) onTipPercentChange(cleaned)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = { Text(stringResource(R.string.tip_percentage)) },
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = stringResource(R.string.tip_split),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (splitCount == 1) {
                    stringResource(R.string.tip_person_singular)
                } else {
                    stringResource(R.string.tip_people_count, splitCount)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = { onSplitChange(splitCount - 1) },
                enabled = splitCount > 1
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = stringResource(R.string.tip_decrease_split))
            }
            FilledTonalIconButton(
                onClick = { onSplitChange(splitCount + 1) },
                enabled = splitCount < 99
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.tip_increase_split))
            }
        }
    }

    Card(
        onClick = { if (bill > 0.0) onCopy(primaryCopyValue) },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (splitCount > 1) R.string.tip_per_person_label else R.string.tip_total_label
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = primaryCopyValue,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (bill > 0.0) {
                    IconButton(onClick = { onCopy(primaryCopyValue) }) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.tip_amount_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = MathEvaluator.formatCurrency(tipAmount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.tip_total_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = MathEvaluator.formatCurrency(total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}
