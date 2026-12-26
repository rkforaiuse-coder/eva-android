package com.rushikesh.eva.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private data class FinSummary(
    val income: Double = 0.0,
    val expense: Double = 0.0,
    val monthSavings: Double = 0.0,
    val netBalance: Double = 0.0,
    val monthlyBudget: Double = 0.0,
    val totalGoalSaved: Double = 0.0,
    val totalGoalTarget: Double = 0.0,
    val needsReviewCount: Int = 0
)

private data class FinCatTotal(val category: String, val total: Double, val count: Int)

private data class FinTx(
    val id: String,
    val txType: String,
    val amount: Double,
    val merchant: String,
    val category: String,
    val paymentMode: String,
    val accountHint: String,
    val note: String,
    val source: String,
    val needsReview: Boolean,
    val txTs: Double
)

private data class FinGoal(
    val id: String,
    val name: String,
    val targetAmount: Double,
    val savedAmount: Double,
    val category: String,
    val note: String
)

private data class FinDashboardData(
    val month: String = "",
    val summary: FinSummary = FinSummary(),
    val categories: List<FinCatTotal> = emptyList(),
    val needsReview: List<FinTx> = emptyList(),
    val transactions: List<FinTx> = emptyList(),
    val goals: List<FinGoal> = emptyList()
)

private val finHttp by lazy {
    OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build()
}
private val finGson by lazy { Gson() }
private val finJsonMedia = "application/json; charset=utf-8".toMediaType()

private val QUICK_CATS = listOf(
    "Food & Dining",
    "Groceries & Milk",
    "Fuel & Vehicle",
    "Bills & Utilities",
    "Home & Hardware",
    "Shopping",
    "Health & Medical",
    "Travel & Commute",
    "Investments & Savings",
    "Transfer",
    "Other"
)

private fun fmtInr(v: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale("en", "IN")).apply { maximumFractionDigits = 0 }
    val sign = if (v < 0) "-" else ""
    return "${sign}₹${nf.format(kotlin.math.abs(v))}"
}

private fun monthKeyFromOffset(offset: Int): Pair<String, String> {
    val cal = Calendar.getInstance()
    cal.set(Calendar.DAY_OF_MONTH, 1)
    cal.add(Calendar.MONTH, offset)
    val key = SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)
    val label = SimpleDateFormat("MMMM yyyy", Locale.US).format(cal.time)
    return key to label
}

private fun fmtTxTime(sec: Double): String {
    if (sec <= 0.0) return ""
    return runCatching {
        SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date((sec * 1000.0).toLong()))
    }.getOrDefault("")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinanceDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var monthOffset by remember { mutableIntStateOf(0) }
    val (monthKey, monthLabel) = remember(monthOffset) { monthKeyFromOffset(monthOffset) }

    var data by remember { mutableStateOf(FinDashboardData(month = monthKey)) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeTab by remember { mutableStateOf("overview") }
    var txFilter by remember { mutableStateOf("all") }

    var showAddTx by remember { mutableStateOf(false) }
    var txTypeInput by remember { mutableStateOf("expense") }
    var txAmtInput by remember { mutableStateOf("") }
    var txMerchInput by remember { mutableStateOf("") }
    var txCatInput by remember { mutableStateOf("Food & Dining") }
    var txNoteInput by remember { mutableStateOf("") }

    var showBudgetEdit by remember { mutableStateOf(false) }
    var budgetInput by remember { mutableStateOf("") }

    var showAddGoal by remember { mutableStateOf(false) }
    var goalNameInput by remember { mutableStateOf("") }
    var goalTargetInput by remember { mutableStateOf("") }
    var goalSavedInput by remember { mutableStateOf("") }

    var contributeGoal by remember { mutableStateOf<FinGoal?>(null) }
    var contributeAmt by remember { mutableStateOf("") }
    var recatTx by remember { mutableStateOf<FinTx?>(null) }

    suspend fun baseUrl(): String =
        SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')

    fun parseTxList(arr: com.google.gson.JsonArray?): List<FinTx> {
        val out = mutableListOf<FinTx>()
        if (arr == null) return out
        for (el in arr) {
            val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            out.add(
                FinTx(
                    id = o.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    txType = o.get("tx_type")?.takeIf { !it.isJsonNull }?.asString.orEmpty().ifBlank { "expense" },
                    amount = o.get("amount")?.asDouble ?: 0.0,
                    merchant = o.get("merchant")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    category = o.get("category")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    paymentMode = o.get("payment_mode")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    accountHint = o.get("account_hint")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    note = o.get("note")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    source = o.get("source")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    needsReview = (o.get("needs_review")?.asInt ?: 0) != 0,
                    txTs = o.get("tx_ts")?.asDouble ?: 0.0
                )
            )
        }
        return out
    }

    suspend fun loadDashboard() {
        loading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val url = "${baseUrl()}/api/finance/dashboard?month=$monthKey"
                val req = Request.Builder().url(url).get().build()
                finHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Server HTTP ${resp.code}")
                    val root = finGson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                    val s = root.getAsJsonObject("summary")
                    val summary = FinSummary(
                        income = s?.get("income")?.asDouble ?: 0.0,
                        expense = s?.get("expense")?.asDouble ?: 0.0,
                        monthSavings = s?.get("month_savings")?.asDouble ?: 0.0,
                        netBalance = s?.get("net_balance")?.asDouble ?: 0.0,
                        monthlyBudget = s?.get("monthly_budget")?.asDouble ?: 0.0,
                        totalGoalSaved = s?.get("total_goal_saved")?.asDouble ?: 0.0,
                        totalGoalTarget = s?.get("total_goal_target")?.asDouble ?: 0.0,
                        needsReviewCount = s?.get("needs_review_count")?.asInt ?: 0
                    )
                    val cats = mutableListOf<FinCatTotal>()
                    root.getAsJsonArray("categories")?.forEach { el ->
                        val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                        cats.add(
                            FinCatTotal(
                                category = o.get("category")?.asString.orEmpty(),
                                total = o.get("total")?.asDouble ?: 0.0,
                                count = o.get("count")?.asInt ?: 0
                            )
                        )
                    }
                    val goals = mutableListOf<FinGoal>()
                    root.getAsJsonArray("goals")?.forEach { el ->
                        val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                        goals.add(
                            FinGoal(
                                id = o.get("id")?.asString.orEmpty(),
                                name = o.get("name")?.asString.orEmpty(),
                                targetAmount = o.get("target_amount")?.asDouble ?: 0.0,
                                savedAmount = o.get("saved_amount")?.asDouble ?: 0.0,
                                category = o.get("category")?.asString.orEmpty(),
                                note = o.get("note")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                            )
                        )
                    }
                    FinDashboardData(
                        month = root.get("month")?.asString ?: monthKey,
                        summary = summary,
                        categories = cats,
                        needsReview = parseTxList(root.getAsJsonArray("needs_review")),
                        transactions = parseTxList(root.getAsJsonArray("transactions")),
                        goals = goals
                    )
                }
            }
        }
        res.onSuccess { data = it }
            .onFailure { errorMsg = it.message ?: "Failed to load finance data" }
        loading = false
    }

    fun postJson(path: String, body: JsonObject, okMsg: String, onDone: () -> Unit = {}) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("${baseUrl()}$path")
                        .post(body.toString().toRequestBody(finJsonMedia))
                        .build()
                    finHttp.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            if (ok) {
                Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                onDone()
                loadDashboard()
            } else {
                Toast.makeText(context, "Update failed — check server connection", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deletePath(path: String, okMsg: String) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${baseUrl()}$path").delete().build()
                    finHttp.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            if (ok) {
                Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                loadDashboard()
            }
        }
    }

    fun buildMonthReport(): String = buildString {
        val s = data.summary
        appendLine("Finance Summary — $monthLabel")
        appendLine("Income: ${fmtInr(s.income)}")
        appendLine("Expenses: ${fmtInr(s.expense)}" + if (s.monthlyBudget > 0) " / Budget ${fmtInr(s.monthlyBudget)}" else "")
        appendLine("Savings (this month): ${fmtInr(s.monthSavings)}")
        appendLine("Net Cashflow: ${fmtInr(s.netBalance)}")
        appendLine("Total Savings Goals: ${fmtInr(s.totalGoalSaved)} / ${fmtInr(s.totalGoalTarget)}")
        if (data.categories.isNotEmpty()) {
            appendLine()
            appendLine("Expenses by Category:")
            data.categories.forEach { c -> appendLine("- ${c.category}: ${fmtInr(c.total)} (${c.count} txns)") }
        }
    }

    LaunchedEffect(monthKey) { loadDashboard() }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EvaColors.EvaPrimary,
        unfocusedBorderColor = EvaColors.BorderSubtle,
        focusedTextColor = EvaColors.TextPrimary,
        unfocusedTextColor = EvaColors.TextPrimary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            shape = RoundedCornerShape(22.dp),
            color = EvaColors.EvaBg,
            border = BorderStroke(1.dp, EvaColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Crisp Single-Line Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AccountBalanceWallet, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Finance & Savings",
                            color = EvaColors.TextPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Auto-tracked by ${com.rushikesh.eva.config.AppBrandName}",
                            color = EvaColors.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        onClick = { showAddTx = !showAddTx },
                        shape = RoundedCornerShape(50),
                        color = if (showAddTx) EvaColors.EvaPrimary else EvaColors.EvaPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                if (showAddTx) Icons.Rounded.Close else Icons.Rounded.Add,
                                "Add",
                                tint = if (showAddTx) Color(0xFF0A0F1A) else EvaColors.EvaPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                if (showAddTx) "Close" else "Add",
                                color = if (showAddTx) Color(0xFF0A0F1A) else EvaColors.EvaPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = { scope.launch { loadDashboard() } }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                HorizontalDivider(color = EvaColors.BorderSubtle)

                // Dedicated Month Selector + Full-Width 3-Segment Tabs
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(onClick = { monthOffset -= 1 }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.ChevronLeft, "Previous", tint = EvaColors.TextSecondary)
                        }
                        Text(
                            monthLabel,
                            color = EvaColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        IconButton(
                            onClick = { if (monthOffset < 0) monthOffset += 1 },
                            enabled = monthOffset < 0,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                "Next",
                                tint = if (monthOffset < 0) EvaColors.TextSecondary else EvaColors.TextMuted.copy(alpha = 0.3f)
                            )
                        }
                    }

                    // Full-width segmented tab bar (no crushing)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EvaColors.EvaSurface,
                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("overview" to "Overview", "transactions" to "Transactions", "savings" to "Savings").forEach { (k, lbl) ->
                                val sel = activeTab == k
                                Surface(
                                    onClick = { activeTab = k },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) EvaColors.EvaPrimary.copy(alpha = 0.2f) else Color.Transparent,
                                    border = if (sel) BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.45f)) else null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        lbl,
                                        color = if (sel) EvaColors.EvaPrimary else EvaColors.TextSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Scrollable Body (Form + Content cleanly scroll together, never hitting nav bar)
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading && data.transactions.isEmpty() && data.goals.isEmpty() && !showAddTx -> {
                            CircularProgressIndicator(color = EvaColors.EvaPrimary, modifier = Modifier.align(Alignment.Center))
                        }
                        errorMsg != null && data.transactions.isEmpty() && !showAddTx -> {
                            Column(modifier = Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(errorMsg ?: "Error", color = EvaColors.Danger, fontSize = 14.sp)
                                Spacer(Modifier.height(10.dp))
                                FinPill("Retry", true) { scope.launch { loadDashboard() } }
                            }
                        }
                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 26.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Add Transaction Form inside LazyColumn so it scrolls cleanly with IME
                                if (showAddTx) {
                                    item(key = "add_tx_card") {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text("Add Transaction", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    listOf("expense" to "Expense", "income" to "Income", "savings" to "Savings").forEach { (k, lbl) ->
                                                        FinPill(lbl, txTypeInput == k) {
                                                            txTypeInput = k
                                                            if (k == "income") txCatInput = "Salary & Income"
                                                            else if (k == "savings") txCatInput = "Investments & Savings"
                                                            else if (txCatInput == "Salary & Income") txCatInput = "Food & Dining"
                                                        }
                                                    }
                                                }
                                                // Equal-height single-line fields
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    OutlinedTextField(
                                                        value = txAmtInput,
                                                        onValueChange = { txAmtInput = it },
                                                        label = { Text("Amount (₹)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    OutlinedTextField(
                                                        value = txMerchInput,
                                                        onValueChange = { txMerchInput = it },
                                                        label = { Text("Merchant", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.weight(1.25f)
                                                    )
                                                }
                                                if (txTypeInput == "expense") {
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        QUICK_CATS.take(8).forEach { c ->
                                                            FinPill(c.substringBefore(" &"), txCatInput == c) { txCatInput = c }
                                                        }
                                                    }
                                                }
                                                OutlinedTextField(
                                                    value = txNoteInput,
                                                    onValueChange = { txNoteInput = it },
                                                    label = { Text("Note (optional)", color = EvaColors.TextMuted, maxLines = 1) },
                                                    singleLine = true,
                                                    colors = tfColors,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    FinPill("Cancel", false) { showAddTx = false }
                                                    Spacer(Modifier.width(10.dp))
                                                    Surface(
                                                        onClick = {
                                                            val amt = txAmtInput.toDoubleOrNull() ?: 0.0
                                                            if (amt <= 0) {
                                                                Toast.makeText(context, "Enter a valid amount", Toast.LENGTH_SHORT).show()
                                                            } else {
                                                                val body = JsonObject().apply {
                                                                    addProperty("tx_type", txTypeInput)
                                                                    addProperty("amount", amt)
                                                                    addProperty("merchant", txMerchInput.trim().ifBlank { txCatInput })
                                                                    addProperty("category", txCatInput)
                                                                    addProperty("note", txNoteInput.trim())
                                                                }
                                                                postJson("/api/finance/tx", body, "Transaction saved") {
                                                                    txAmtInput = ""
                                                                    txMerchInput = ""
                                                                    txNoteInput = ""
                                                                    showAddTx = false
                                                                }
                                                            }
                                                        },
                                                        shape = RoundedCornerShape(50),
                                                        color = EvaColors.EvaPrimary
                                                    ) {
                                                        Text(
                                                            "Save",
                                                            color = Color(0xFF0A0F1A),
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 13.sp,
                                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Needs Review Banner
                                if (data.needsReview.isNotEmpty() && activeTab != "savings") {
                                    item(key = "needs_review_box") {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color(0xFFF59E0B).copy(alpha = 0.1f),
                                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.Warning, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        "Needs Clarification (${data.needsReview.size})",
                                                        color = Color(0xFFF59E0B),
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.5.sp
                                                    )
                                                }
                                                data.needsReview.take(3).forEach { item ->
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = EvaColors.EvaSurface,
                                                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Text(
                                                                "${fmtInr(item.amount)} • ${item.merchant} (${item.paymentMode})",
                                                                color = EvaColors.TextPrimary,
                                                                fontWeight = FontWeight.SemiBold,
                                                                fontSize = 13.5.sp
                                                            )
                                                            Text(fmtTxTime(item.txTs), color = EvaColors.TextMuted, fontSize = 11.sp)
                                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                listOf("Food & Dining", "Groceries & Milk", "Fuel & Vehicle", "Bills & Utilities", "Home & Hardware", "Shopping", "Transfer", "Other").forEach { cat ->
                                                                    FinPill(cat.substringBefore(" &"), false) {
                                                                        val b = JsonObject().apply {
                                                                            addProperty("category", cat)
                                                                            addProperty("learn", true)
                                                                        }
                                                                        postJson("/api/finance/tx/${item.id}/clarify", b, "Saved under $cat")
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

                                if (activeTab == "overview") {
                                    item(key = "summary_card") {
                                        val s = data.summary
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = EvaColors.EvaSurface,
                                            border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column {
                                                        Text("Net Cashflow", color = EvaColors.TextMuted, fontSize = 12.sp)
                                                        Text(
                                                            fmtInr(s.netBalance),
                                                            color = if (s.netBalance >= 0) EvaColors.Success else EvaColors.Danger,
                                                            fontSize = 26.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text("Total Saved (Goals)", color = EvaColors.TextMuted, fontSize = 12.sp)
                                                        Text(
                                                            fmtInr(s.totalGoalSaved),
                                                            color = EvaColors.EvaPrimary,
                                                            fontSize = 19.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }

                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    StatTile("Income", fmtInr(s.income), EvaColors.Success, Modifier.weight(1f))
                                                    StatTile("Expenses", fmtInr(s.expense), EvaColors.Danger, Modifier.weight(1f))
                                                    StatTile("Saved (Mo)", fmtInr(s.monthSavings), EvaColors.EvaPrimary, Modifier.weight(1f))
                                                }

                                                HorizontalDivider(color = EvaColors.BorderSubtle)
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        if (s.monthlyBudget > 0) "Monthly Budget: ${fmtInr(s.expense)} / ${fmtInr(s.monthlyBudget)}"
                                                        else "Monthly Budget: Not set",
                                                        color = EvaColors.TextSecondary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    FinPill(if (showBudgetEdit) "Close" else "Set Budget", false) {
                                                        budgetInput = if (s.monthlyBudget > 0) s.monthlyBudget.toLong().toString() else ""
                                                        showBudgetEdit = !showBudgetEdit
                                                    }
                                                }
                                                if (s.monthlyBudget > 0) {
                                                    val pct = (s.expense / s.monthlyBudget).toFloat().coerceIn(0f, 1f)
                                                    val barColor = when {
                                                        s.expense > s.monthlyBudget -> EvaColors.Danger
                                                        pct > 0.8f -> Color(0xFFF59E0B)
                                                        else -> EvaColors.Success
                                                    }
                                                    CleanBar(pct, barColor)
                                                }
                                                if (showBudgetEdit) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedTextField(
                                                            value = budgetInput,
                                                            onValueChange = { budgetInput = it },
                                                            label = { Text("Limit (₹)", color = EvaColors.TextMuted) },
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Surface(
                                                            onClick = {
                                                                val lim = budgetInput.toDoubleOrNull() ?: 0.0
                                                                val b = JsonObject().apply { addProperty("monthly_limit", lim) }
                                                                postJson("/api/finance/budget", b, "Monthly budget updated") { showBudgetEdit = false }
                                                            },
                                                            shape = RoundedCornerShape(50),
                                                            color = EvaColors.EvaPrimary
                                                        ) {
                                                            Icon(Icons.Rounded.Check, "Save", tint = Color(0xFF0A0F1A), modifier = Modifier.padding(10.dp).size(20.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    item(key = "cat_header") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Expenses by Category", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                FinIconBtn(Icons.Rounded.ContentCopy, "Copy") {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("Finance Summary", buildMonthReport()))
                                                    Toast.makeText(context, "Report copied", Toast.LENGTH_SHORT).show()
                                                }
                                                FinIconBtn(Icons.Rounded.Share, "Share") {
                                                    val i = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_TEXT, buildMonthReport())
                                                    }
                                                    context.startActivity(Intent.createChooser(i, "Share Finance Report"))
                                                }
                                            }
                                        }
                                    }

                                    if (data.categories.isEmpty()) {
                                        item(key = "no_cats") {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "No expenses recorded for $monthLabel yet. Bank SMS & UPI alerts are captured automatically, or tap + Add above.",
                                                    color = EvaColors.TextMuted,
                                                    fontSize = 13.sp,
                                                    modifier = Modifier.padding(16.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        val totalExp = data.summary.expense.coerceAtLeast(1.0)
                                        items(data.categories, key = { it.category }) { c ->
                                            val pct = (c.total / totalExp).toFloat().coerceIn(0.03f, 1f)
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                        Text("${c.category} (${c.count})", color = EvaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                                        Text(
                                                            "${fmtInr(c.total)} (${(c.total * 100 / totalExp).toInt()}%)",
                                                            color = EvaColors.TextPrimary,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                    CleanBar(pct, EvaColors.EvaPrimary)
                                                }
                                            }
                                        }
                                    }
                                }

                                if (activeTab == "transactions") {
                                    item(key = "tx_filters") {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("all" to "All", "expense" to "Expenses", "income" to "Income", "savings" to "Savings").forEach { (k, lbl) ->
                                                FinPill(lbl, txFilter == k) { txFilter = k }
                                            }
                                        }
                                    }
                                    val filtered = data.transactions.filter { txFilter == "all" || it.txType == txFilter }
                                    if (filtered.isEmpty()) {
                                        item(key = "no_tx") {
                                            Text("No transactions for this filter in $monthLabel.", color = EvaColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                                        }
                                    } else {
                                        items(filtered, key = { it.id }) { tx ->
                                            val amtColor = when (tx.txType) {
                                                "income" -> EvaColors.Success
                                                "savings" -> EvaColors.EvaPrimary
                                                else -> EvaColors.TextPrimary
                                            }
                                            val prefix = if (tx.txType == "income") "+" else if (tx.txType == "expense") "-" else ""
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, if (tx.needsReview) Color(0xFFF59E0B).copy(alpha = 0.55f) else EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(tx.merchant, color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(
                                                                "${tx.category} • ${tx.paymentMode}" + (if (tx.accountHint.isNotBlank()) " (${tx.accountHint})" else ""),
                                                                color = EvaColors.TextMuted,
                                                                fontSize = 12.sp
                                                            )
                                                        }
                                                        Text("$prefix${fmtInr(tx.amount)}", color = amtColor, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                                    }
                                                    if (tx.note.isNotBlank()) {
                                                        Text(tx.note, color = EvaColors.TextSecondary, fontSize = 12.sp)
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                                        Text("${fmtTxTime(tx.txTs)} • ${tx.source}", color = EvaColors.TextMuted, fontSize = 11.sp)
                                                        Row {
                                                            IconButton(onClick = { recatTx = if (recatTx?.id == tx.id) null else tx }, modifier = Modifier.size(28.dp)) {
                                                                Icon(Icons.Rounded.Edit, "Recategorize", tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp))
                                                            }
                                                            IconButton(onClick = { deletePath("/api/finance/tx/${tx.id}", "Transaction deleted") }, modifier = Modifier.size(28.dp)) {
                                                                Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                    if (recatTx?.id == tx.id) {
                                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            QUICK_CATS.forEach { cat ->
                                                                FinPill(cat.substringBefore(" &"), tx.category == cat) {
                                                                    val b = JsonObject().apply {
                                                                        addProperty("category", cat)
                                                                        addProperty("learn", true)
                                                                    }
                                                                    postJson("/api/finance/tx/${tx.id}/clarify", b, "Updated to $cat") { recatTx = null }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (activeTab == "savings") {
                                    item(key = "goals_hdr") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Icon(Icons.Rounded.Savings, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(20.dp))
                                                Text("Savings Goals & Pots", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                            }
                                            FinPill(if (showAddGoal) "Cancel" else "+ New Goal", true) { showAddGoal = !showAddGoal }
                                        }
                                    }

                                    if (showAddGoal) {
                                        item(key = "add_goal_form") {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    OutlinedTextField(
                                                        value = goalNameInput,
                                                        onValueChange = { goalNameInput = it },
                                                        label = { Text("Goal Name (e.g. Emergency Fund)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedTextField(
                                                            value = goalTargetInput,
                                                            onValueChange = { goalTargetInput = it },
                                                            label = { Text("Target (₹)", color = EvaColors.TextMuted, maxLines = 1) },
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        OutlinedTextField(
                                                            value = goalSavedInput,
                                                            onValueChange = { goalSavedInput = it },
                                                            label = { Text("Saved (₹)", color = EvaColors.TextMuted, maxLines = 1) },
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                        Surface(
                                                            onClick = {
                                                                val nm = goalNameInput.trim()
                                                                if (nm.isBlank()) {
                                                                    Toast.makeText(context, "Enter goal name", Toast.LENGTH_SHORT).show()
                                                                } else {
                                                                    val b = JsonObject().apply {
                                                                        addProperty("name", nm)
                                                                        addProperty("target_amount", goalTargetInput.toDoubleOrNull() ?: 0.0)
                                                                        addProperty("saved_amount", goalSavedInput.toDoubleOrNull() ?: 0.0)
                                                                    }
                                                                    postJson("/api/finance/goals", b, "Savings goal saved") {
                                                                        goalNameInput = ""
                                                                        goalTargetInput = ""
                                                                        goalSavedInput = ""
                                                                        showAddGoal = false
                                                                    }
                                                                }
                                                            },
                                                            shape = RoundedCornerShape(50),
                                                            color = EvaColors.EvaPrimary
                                                        ) {
                                                            Text("Save Goal", color = Color(0xFF0A0F1A), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (data.goals.isEmpty()) {
                                        item(key = "no_goals") {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "No savings goals yet. Tap + New Goal or ask ${com.rushikesh.eva.config.AppBrandName} to create one (e.g. Emergency Fund, Home Interiors, SIP).",
                                                    color = EvaColors.TextMuted,
                                                    fontSize = 13.sp,
                                                    modifier = Modifier.padding(16.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        items(data.goals, key = { it.id }) { g ->
                                            val pct = if (g.targetAmount > 0) (g.savedAmount / g.targetAmount).toFloat().coerceIn(0f, 1f) else 0f
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(g.name, color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                                            Text(
                                                                "${fmtInr(g.savedAmount)} saved" + if (g.targetAmount > 0) " of ${fmtInr(g.targetAmount)} (${(pct * 100).toInt()}%)" else "",
                                                                color = EvaColors.EvaPrimary,
                                                                fontSize = 12.5.sp
                                                            )
                                                        }
                                                        FinPill("+ Add ₹", true) {
                                                            contributeGoal = if (contributeGoal?.id == g.id) null else g
                                                            contributeAmt = ""
                                                        }
                                                        IconButton(onClick = { deletePath("/api/finance/goals/${g.id}", "Goal deleted") }, modifier = Modifier.size(30.dp)) {
                                                            Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(17.dp))
                                                        }
                                                    }
                                                    if (g.targetAmount > 0) {
                                                        CleanBar(pct.coerceAtLeast(0.02f), EvaColors.Success)
                                                    }
                                                    if (contributeGoal?.id == g.id) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            OutlinedTextField(
                                                                value = contributeAmt,
                                                                onValueChange = { contributeAmt = it },
                                                                label = { Text("Add amount (₹)", color = EvaColors.TextMuted) },
                                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                                singleLine = true,
                                                                colors = tfColors,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            Surface(
                                                                onClick = {
                                                                    val a = contributeAmt.toDoubleOrNull() ?: 0.0
                                                                    if (a > 0) {
                                                                        val b = JsonObject().apply { addProperty("amount", a) }
                                                                        postJson("/api/finance/goals/${g.id}/add", b, "Added ${fmtInr(a)} to ${g.name}") {
                                                                            contributeGoal = null
                                                                        }
                                                                    }
                                                                },
                                                                shape = RoundedCornerShape(50),
                                                                color = EvaColors.Success
                                                            ) {
                                                                Icon(Icons.Rounded.Check, "Add", tint = Color.White, modifier = Modifier.padding(10.dp).size(18.dp))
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
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = EvaColors.EvaCard,
        border = BorderStroke(1.dp, EvaColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = EvaColors.TextMuted, fontSize = 11.sp, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(value, color = valueColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CleanBar(fraction: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(50))
            .background(EvaColors.EvaCard)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(color)
        )
    }
}

@Composable
private fun FinPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) EvaColors.EvaPrimary.copy(alpha = 0.18f) else EvaColors.EvaCard,
        border = BorderStroke(1.dp, if (selected) EvaColors.EvaPrimary.copy(alpha = 0.5f) else EvaColors.BorderSubtle)
    ) {
        Text(
            label,
            color = if (selected) EvaColors.EvaPrimary else EvaColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun FinIconBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = EvaColors.EvaCard,
        border = BorderStroke(1.dp, EvaColors.BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, label, tint = EvaColors.TextSecondary, modifier = Modifier.size(13.dp))
            Text(label, color = EvaColors.TextSecondary, fontSize = 11.5.sp)
        }
    }
}
