package com.rushikesh.eva.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EgAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

private data class VaultDocItem(
    val id: String,
    val title: String,
    val category: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val expiryDate: String,
    val daysUntilExpiry: Int?,
    val note: String,
    val summary: String
)

private data class VaultPwdItem(
    val id: String,
    val title: String,
    val category: String,
    val username: String,
    val password: String,
    val url: String,
    val notes: String
)

private val vaultHttp by lazy {
    EgAuth.newClientBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
}
private val vaultGson by lazy { Gson() }
private val vaultJsonMedia = "application/json; charset=utf-8".toMediaType()

private val DOC_CATS = listOf("ID & Govt", "Vehicle", "Insurance", "Home & Property", "Warranty & Bills", "Finance & Tax", "Medical", "Other")
private val PWD_CATS = listOf("Banking", "Work", "Server & Cloud", "Social", "Shopping", "Personal", "Other")

private fun generateStrongPassword(len: Int = 16): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789@#\$%&*!?"
    val rng = SecureRandom()
    return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
}

private fun copySecretToClipboard(context: Context, label: String, value: String, isSensitive: Boolean) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, value)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun resolveUriMeta(context: Context, uri: Uri): Pair<String, String> {
    var name = "document"
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && c.moveToFirst()) {
            name = c.getString(idx).orEmpty().ifBlank { "document" }
        }
    }
    val mime = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
    return name to mime
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf("docs") } // docs | passwords
    var docs by remember { mutableStateOf<List<VaultDocItem>>(emptyList()) }
    var passwords by remember { mutableStateOf<List<VaultPwdItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var docCatFilter by remember { mutableStateOf("All") }
    var pwdCatFilter by remember { mutableStateOf("All") }
    var revealedPwdIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Upload Document Form
    var showAddDoc by remember { mutableStateOf(false) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedFilename by remember { mutableStateOf("") }
    var pickedMime by remember { mutableStateOf("") }
    var docTitle by remember { mutableStateOf("") }
    var docCat by remember { mutableStateOf("ID & Govt") }
    var docExpiry by remember { mutableStateOf("") }
    var docNote by remember { mutableStateOf("") }
    var runOcr by remember { mutableStateOf(true) }

    // Add/Edit Password Form
    var showAddPwd by remember { mutableStateOf(false) }
    var editPwdId by remember { mutableStateOf("") }
    var pwdTitle by remember { mutableStateOf("") }
    var pwdCat by remember { mutableStateOf("Banking") }
    var pwdUser by remember { mutableStateOf("") }
    var pwdPass by remember { mutableStateOf("") }
    var pwdUrl by remember { mutableStateOf("") }
    var pwdNotes by remember { mutableStateOf("") }

    // Wipe temporary decrypted preview files when Vault closes
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                File(context.cacheDir, "vault_preview").deleteRecursively()
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedUri = uri
            val (fn, mime) = resolveUriMeta(context, uri)
            pickedFilename = fn
            pickedMime = mime
            if (docTitle.isBlank()) {
                docTitle = fn.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').take(60)
            }
        }
    }

    suspend fun baseUrl(): String =
        SettingsStore(context).settingsFlow.first().cleanWorkerUrl().trimEnd('/')

    suspend fun loadVault() {
        loading = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("${baseUrl()}/api/vault/overview").get().build()
                vaultHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Vault HTTP ${resp.code}")
                    val root = vaultGson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                    val dList = mutableListOf<VaultDocItem>()
                    root.getAsJsonArray("docs")?.forEach { el ->
                        val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                        dList.add(
                            VaultDocItem(
                                id = o.get("id")?.asString.orEmpty(),
                                title = o.get("title")?.asString.orEmpty(),
                                category = o.get("category")?.asString.orEmpty(),
                                filename = o.get("filename")?.asString.orEmpty(),
                                mimeType = o.get("mime_type")?.asString.orEmpty(),
                                sizeBytes = o.get("size_bytes")?.asLong ?: 0L,
                                expiryDate = o.get("expiry_date")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                daysUntilExpiry = o.get("days_until_expiry")?.takeIf { !it.isJsonNull }?.asInt,
                                note = o.get("note")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                summary = o.get("summary")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                            )
                        )
                    }
                    val pList = mutableListOf<VaultPwdItem>()
                    root.getAsJsonArray("passwords")?.forEach { el ->
                        val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                        pList.add(
                            VaultPwdItem(
                                id = o.get("id")?.asString.orEmpty(),
                                title = o.get("title")?.asString.orEmpty(),
                                category = o.get("category")?.asString.orEmpty(),
                                username = o.get("username")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                password = o.get("password")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                url = o.get("url")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                                notes = o.get("notes")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                            )
                        )
                    }
                    dList to pList
                }
            }
        }
        res.onSuccess { (d, p) ->
            docs = d
            passwords = p
        }.onFailure {
            errorMsg = it.message ?: "Failed to load Personal Vault"
        }
        loading = false
    }

    fun openDocument(doc: VaultDocItem) {
        scope.launch {
            Toast.makeText(context, "Decrypting ${doc.title}...", Toast.LENGTH_SHORT).show()
            val fileRes = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${baseUrl()}/api/vault/docs/${doc.id}/file").get().build()
                    vaultHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val bytes = resp.body?.bytes() ?: error("Empty file")
                        val dir = File(context.cacheDir, "vault_preview").apply { mkdirs() }
                        val safeName = doc.filename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "${doc.id}.bin" }
                        val outFile = File(dir, safeName)
                        outFile.writeBytes(bytes)
                        outFile
                    }
                }
            }
            fileRes.onSuccess { f ->
                runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.vaultprovider", f)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, doc.mimeType.ifBlank { "*/*" })
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Open ${doc.title}"))
                }.onFailure {
                    Toast.makeText(context, "No viewer app found for ${doc.mimeType}", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(context, "Open failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun uploadDocument() {
        val uri = pickedUri
        val ttl = docTitle.trim()
        if (uri == null || ttl.isBlank()) {
            Toast.makeText(context, "Select a file and enter title", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            saving = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Cannot read selected file")
                    if (bytes.size > 18 * 1024 * 1024) error("File must be under 18 MB")
                    val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    val body = JsonObject().apply {
                        addProperty("title", ttl)
                        addProperty("category", docCat)
                        addProperty("filename", pickedFilename.ifBlank { "document" })
                        addProperty("mime_type", pickedMime.ifBlank { "application/octet-stream" })
                        addProperty("content_b64", b64)
                        addProperty("expiry_date", docExpiry.trim())
                        addProperty("note", docNote.trim())
                        addProperty("run_ocr", runOcr)
                    }
                    val req = Request.Builder()
                        .url("${baseUrl()}/api/vault/docs")
                        .post(body.toString().toRequestBody(vaultJsonMedia))
                        .build()
                    vaultHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("Upload HTTP ${resp.code}")
                        true
                    }
                }
            }
            saving = false
            res.onSuccess {
                Toast.makeText(context, "Encrypted & saved '$ttl'", Toast.LENGTH_SHORT).show()
                pickedUri = null
                pickedFilename = ""
                pickedMime = ""
                docTitle = ""
                docExpiry = ""
                docNote = ""
                showAddDoc = false
                loadVault()
            }.onFailure {
                Toast.makeText(context, it.message ?: "Upload failed", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun savePassword() {
        val ttl = pwdTitle.trim()
        val pw = pwdPass.trim()
        if (ttl.isBlank() || pw.isBlank()) {
            Toast.makeText(context, "Enter service name and password", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            saving = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val body = JsonObject().apply {
                        if (editPwdId.isNotBlank()) addProperty("id", editPwdId)
                        addProperty("title", ttl)
                        addProperty("category", pwdCat)
                        addProperty("username", pwdUser.trim())
                        addProperty("password", pw)
                        addProperty("url", pwdUrl.trim())
                        addProperty("notes", pwdNotes.trim())
                    }
                    val req = Request.Builder()
                        .url("${baseUrl()}/api/vault/passwords")
                        .post(body.toString().toRequestBody(vaultJsonMedia))
                        .build()
                    vaultHttp.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            saving = false
            if (ok) {
                Toast.makeText(context, "Password encrypted & saved", Toast.LENGTH_SHORT).show()
                editPwdId = ""
                pwdTitle = ""
                pwdUser = ""
                pwdPass = ""
                pwdUrl = ""
                pwdNotes = ""
                showAddPwd = false
                loadVault()
            } else {
                Toast.makeText(context, "Save failed — check connection", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deleteEntry(path: String, label: String) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${baseUrl()}$path").delete().build()
                    vaultHttp.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
            }
            if (ok) {
                Toast.makeText(context, "Deleted $label", Toast.LENGTH_SHORT).show()
                loadVault()
            }
        }
    }

    LaunchedEffect(Unit) { loadVault() }

    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EvaColors.TextPrimary,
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
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Shield, null, tint = EvaColors.TextPrimary, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Personal Vault",
                            color = EvaColors.TextPrimary,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "AES-256 Encrypted • Biometric Lock",
                            color = EvaColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        onClick = {
                            if (activeTab == "docs") showAddDoc = !showAddDoc
                            else {
                                if (!showAddPwd) {
                                    editPwdId = ""
                                    pwdTitle = ""
                                    pwdUser = ""
                                    pwdPass = ""
                                    pwdUrl = ""
                                    pwdNotes = ""
                                }
                                showAddPwd = !showAddPwd
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = EvaColors.TextPrimary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.Add, "Add", tint = EvaColors.TextPrimary, modifier = Modifier.size(15.dp))
                            Text("Add", color = EvaColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    IconButton(onClick = { scope.launch { loadVault() } }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Lock, "Lock & Close", tint = EvaColors.TextSecondary, modifier = Modifier.size(19.dp))
                    }
                }

                HorizontalDivider(color = EvaColors.BorderSubtle)

                // Segmented Tabs + Search
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EvaColors.EvaSurface,
                        border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(
                                "docs" to "Documents (${docs.size})",
                                "passwords" to "Passwords (${passwords.size})"
                            ).forEach { (k, lbl) ->
                                val sel = activeTab == k
                                Surface(
                                    onClick = { activeTab = k },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) EvaColors.TextPrimary.copy(alpha = 0.2f) else Color.Transparent,
                                    border = if (sel) BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f)) else null,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        lbl,
                                        color = if (sel) EvaColors.TextPrimary else EvaColors.TextSecondary,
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

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (activeTab == "docs") "Search docs, policy no, insurance..." else "Search passwords, websites, emails...",
                                color = EvaColors.TextMuted,
                                fontSize = 13.sp
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EvaColors.TextMuted, modifier = Modifier.size(18.dp)) },
                        trailingIcon = if (searchQuery.isNotBlank()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, "Clear", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        } else null,
                        singleLine = true,
                        colors = tfColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Body
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading && docs.isEmpty() && passwords.isEmpty() -> {
                            CircularProgressIndicator(color = EvaColors.TextPrimary, modifier = Modifier.align(Alignment.Center))
                        }
                        errorMsg != null && docs.isEmpty() && passwords.isEmpty() -> {
                            Column(modifier = Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(errorMsg ?: "Error", color = EvaColors.Danger, fontSize = 14.sp)
                                Spacer(Modifier.height(10.dp))
                                VaultPill("Retry", true) { scope.launch { loadVault() } }
                            }
                        }
                        else -> {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 26.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // ================= DOCUMENTS TAB =================
                                if (activeTab == "docs") {
                                    if (showAddDoc) {
                                        item(key = "add_doc_form") {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                                    Text("Upload Encrypted Document", color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                                    Surface(
                                                        onClick = { filePicker.launch(arrayOf("application/pdf", "image/*", "text/plain")) },
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = EvaColors.EvaCard,
                                                        border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f)),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Icon(Icons.Rounded.UploadFile, null, tint = EvaColors.TextPrimary, modifier = Modifier.size(20.dp))
                                                            Text(
                                                                if (pickedFilename.isNotBlank()) "Selected: $pickedFilename" else "Pick PDF / Photo from Phone",
                                                                color = if (pickedFilename.isNotBlank()) EvaColors.TextPrimary else EvaColors.TextSecondary,
                                                                fontSize = 13.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    OutlinedTextField(
                                                        value = docTitle,
                                                        onValueChange = { docTitle = it },
                                                        label = { Text("Document Title (e.g. Celerio Insurance)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        DOC_CATS.forEach { c ->
                                                            VaultPill(c, docCat == c) { docCat = c }
                                                        }
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedTextField(
                                                            value = docExpiry,
                                                            onValueChange = { docExpiry = it },
                                                            label = { Text("Expiry YYYY-MM-DD", color = EvaColors.TextMuted, maxLines = 1) },
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        OutlinedTextField(
                                                            value = docNote,
                                                            onValueChange = { docNote = it },
                                                            label = { Text("Note (optional)", color = EvaColors.TextMuted, maxLines = 1) },
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1.1f)
                                                        )
                                                    }
                                                    VaultPill(if (runOcr) "AI OCR Index: ON (Searchable)" else "AI OCR Index: OFF", runOcr) {
                                                        runOcr = !runOcr
                                                    }
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                                        VaultPill("Cancel", false) { showAddDoc = false }
                                                        Spacer(Modifier.width(10.dp))
                                                        Surface(
                                                            onClick = { if (!saving) uploadDocument() },
                                                            shape = RoundedCornerShape(50),
                                                            color = EvaColors.TextPrimary
                                                        ) {
                                                            Text(
                                                                if (saving) "Encrypting..." else "Encrypt & Save",
                                                                color = Color(0xFF0A0F1A),
                                                                fontWeight = FontWeight.SemiBold,
                                                                fontSize = 13.sp,
                                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    item(key = "doc_cats") {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            VaultPill("All", docCatFilter == "All") { docCatFilter = "All" }
                                            DOC_CATS.forEach { c ->
                                                VaultPill(c, docCatFilter == c) { docCatFilter = c }
                                            }
                                        }
                                    }

                                    val q = searchQuery.trim().lowercase()
                                    val filteredDocs = docs.filter { d ->
                                        (docCatFilter == "All" || d.category == docCatFilter) &&
                                            (q.isBlank() || d.title.lowercase().contains(q) || d.category.lowercase().contains(q) ||
                                                d.summary.lowercase().contains(q) || d.note.lowercase().contains(q) || d.filename.lowercase().contains(q))
                                    }

                                    if (filteredDocs.isEmpty()) {
                                        item(key = "no_docs") {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "No documents found. Tap + Add to upload Aadhaar, PAN, RC Book, Insurance, Home Loan, or Warranty PDFs/photos with AES-256 encryption & AI OCR search.",
                                                    color = EvaColors.TextMuted,
                                                    fontSize = 13.sp,
                                                    modifier = Modifier.padding(16.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        items(filteredDocs, key = { it.id }) { d ->
                                            val expDays = d.daysUntilExpiry
                                            val expColor = when {
                                                expDays == null -> EvaColors.TextMuted
                                                expDays < 0 -> EvaColors.Danger
                                                expDays <= 30 -> Color(0xFFF59E0B)
                                                else -> EvaColors.Success
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(15.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Rounded.Description, null, tint = EvaColors.TextPrimary, modifier = Modifier.size(19.dp))
                                                        Spacer(Modifier.width(8.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(d.title, color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(
                                                                "${d.category} • ${formatFileSize(d.sizeBytes)} • ${d.filename}",
                                                                color = EvaColors.TextMuted,
                                                                fontSize = 11.5.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    if (d.summary.isNotBlank()) {
                                                        Text(d.summary, color = EvaColors.TextSecondary, fontSize = 12.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    if (d.note.isNotBlank()) {
                                                        Text("Note: ${d.note}", color = EvaColors.TextMuted, fontSize = 11.5.sp)
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (d.expiryDate.isNotBlank()) {
                                                            val expLbl = when {
                                                                expDays == null -> "Exp ${d.expiryDate}"
                                                                expDays < 0 -> "Expired ${kotlin.math.abs(expDays)}d ago"
                                                                expDays == 0 -> "Expires Today"
                                                                else -> "Exp ${d.expiryDate} (${expDays}d)"
                                                            }
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = expColor.copy(alpha = 0.14f),
                                                                border = BorderStroke(1.dp, expColor.copy(alpha = 0.45f))
                                                            ) {
                                                                Text(expLbl, color = expColor, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                                            }
                                                        } else {
                                                            Text("AES-256 Encrypted", color = EvaColors.TextMuted, fontSize = 11.sp)
                                                        }
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            Surface(
                                                                onClick = { openDocument(d) },
                                                                shape = RoundedCornerShape(50),
                                                                color = EvaColors.TextPrimary.copy(alpha = 0.16f),
                                                                border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f))
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                                ) {
                                                                    Icon(Icons.Rounded.OpenInNew, null, tint = EvaColors.TextPrimary, modifier = Modifier.size(13.dp))
                                                                    Text("Open", color = EvaColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                                }
                                                            }
                                                            IconButton(onClick = { deleteEntry("/api/vault/docs/${d.id}", d.title) }, modifier = Modifier.size(28.dp)) {
                                                                Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // ================= PASSWORDS TAB (100% AI-ISOLATED) =================
                                if (activeTab == "passwords") {
                                    item(key = "pwd_privacy_note") {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = EvaColors.Success.copy(alpha = 0.10f),
                                            border = BorderStroke(1.dp, EvaColors.Success.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Rounded.Key, null, tint = EvaColors.Success, modifier = Modifier.size(16.dp))
                                                Text(
                                                    "100% AI-Isolated • AES-256 Encrypted. Neither Eva nor Guru can ever read your passwords.",
                                                    color = EvaColors.TextSecondary,
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }
                                    }

                                    if (showAddPwd) {
                                        item(key = "add_pwd_form") {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                                    Text(
                                                        if (editPwdId.isBlank()) "Add Encrypted Password" else "Edit Password",
                                                        color = EvaColors.TextPrimary,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 14.5.sp
                                                    )
                                                    OutlinedTextField(
                                                        value = pwdTitle,
                                                        onValueChange = { pwdTitle = it },
                                                        label = { Text("Service / App (e.g. Oracle Cloud, SBI NetBanking)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        PWD_CATS.forEach { c ->
                                                            VaultPill(c, pwdCat == c) { pwdCat = c }
                                                        }
                                                    }
                                                    OutlinedTextField(
                                                        value = pwdUser,
                                                        onValueChange = { pwdUser = it },
                                                        label = { Text("Username / Email / Customer ID", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedTextField(
                                                            value = pwdPass,
                                                            onValueChange = { pwdPass = it },
                                                            label = { Text("Password / PIN", color = EvaColors.TextMuted, maxLines = 1) },
                                                            singleLine = true,
                                                            colors = tfColors,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Surface(
                                                            onClick = { pwdPass = generateStrongPassword(16) },
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = EvaColors.TextPrimary.copy(alpha = 0.16f),
                                                            border = BorderStroke(1.dp, EvaColors.TextPrimary.copy(alpha = 0.45f))
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.AutoFixHigh,
                                                                "Generate Strong Password",
                                                                tint = EvaColors.TextPrimary,
                                                                modifier = Modifier.padding(12.dp).size(20.dp)
                                                            )
                                                        }
                                                    }
                                                    OutlinedTextField(
                                                        value = pwdUrl,
                                                        onValueChange = { pwdUrl = it },
                                                        label = { Text("Website URL (optional)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    OutlinedTextField(
                                                        value = pwdNotes,
                                                        onValueChange = { pwdNotes = it },
                                                        label = { Text("Notes / Recovery hint (optional)", color = EvaColors.TextMuted, maxLines = 1) },
                                                        singleLine = true,
                                                        colors = tfColors,
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                                        VaultPill("Cancel", false) { showAddPwd = false }
                                                        Spacer(Modifier.width(10.dp))
                                                        Surface(
                                                            onClick = { if (!saving) savePassword() },
                                                            shape = RoundedCornerShape(50),
                                                            color = EvaColors.TextPrimary
                                                        ) {
                                                            Text(
                                                                if (saving) "Saving..." else "Save Encrypted",
                                                                color = Color(0xFF0A0F1A),
                                                                fontWeight = FontWeight.SemiBold,
                                                                fontSize = 13.sp,
                                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    item(key = "pwd_cats") {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            VaultPill("All", pwdCatFilter == "All") { pwdCatFilter = "All" }
                                            PWD_CATS.forEach { c ->
                                                VaultPill(c, pwdCatFilter == c) { pwdCatFilter = c }
                                            }
                                        }
                                    }

                                    val q = searchQuery.trim().lowercase()
                                    val filteredPwds = passwords.filter { p ->
                                        (pwdCatFilter == "All" || p.category == pwdCatFilter) &&
                                            (q.isBlank() || p.title.lowercase().contains(q) || p.username.lowercase().contains(q) ||
                                                p.url.lowercase().contains(q) || p.category.lowercase().contains(q))
                                    }

                                    if (filteredPwds.isEmpty()) {
                                        item(key = "no_pwds") {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "No passwords saved yet. Tap + Add to store logins like Oracle Cloud, Banking, DuckDNS, or Work accounts safely.",
                                                    color = EvaColors.TextMuted,
                                                    fontSize = 13.sp,
                                                    modifier = Modifier.padding(16.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        items(filteredPwds, key = { it.id }) { p ->
                                            val revealed = p.id in revealedPwdIds
                                            Surface(
                                                shape = RoundedCornerShape(15.dp),
                                                color = EvaColors.EvaSurface,
                                                border = BorderStroke(1.dp, EvaColors.BorderSubtle),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(p.title, color = EvaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(
                                                                p.category + (if (p.url.isNotBlank()) " • ${p.url}" else ""),
                                                                color = EvaColors.TextMuted,
                                                                fontSize = 11.5.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                editPwdId = p.id
                                                                pwdTitle = p.title
                                                                pwdCat = p.category
                                                                pwdUser = p.username
                                                                pwdPass = p.password
                                                                pwdUrl = p.url
                                                                pwdNotes = p.notes
                                                                showAddPwd = true
                                                            },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Rounded.Edit, "Edit", tint = EvaColors.TextPrimary, modifier = Modifier.size(16.dp))
                                                        }
                                                        IconButton(onClick = { deleteEntry("/api/vault/passwords/${p.id}", p.title) }, modifier = Modifier.size(28.dp)) {
                                                            Icon(Icons.Rounded.Delete, "Delete", tint = EvaColors.TextMuted, modifier = Modifier.size(16.dp))
                                                        }
                                                    }

                                                    if (p.username.isNotBlank()) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                "User: ${p.username}",
                                                                color = EvaColors.TextSecondary,
                                                                fontSize = 12.5.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            IconButton(onClick = { copySecretToClipboard(context, "Username", p.username, false) }, modifier = Modifier.size(28.dp)) {
                                                                Icon(Icons.Rounded.ContentCopy, "Copy User", tint = EvaColors.TextSecondary, modifier = Modifier.size(15.dp))
                                                            }
                                                        }
                                                    }

                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            if (revealed) p.password else "••••••••••••",
                                                            color = if (revealed) EvaColors.TextPrimary else EvaColors.TextPrimary,
                                                            fontSize = 13.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Row {
                                                            IconButton(
                                                                onClick = {
                                                                    revealedPwdIds = if (revealed) revealedPwdIds - p.id else revealedPwdIds + p.id
                                                                },
                                                                modifier = Modifier.size(30.dp)
                                                            ) {
                                                                Icon(
                                                                    if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                                    "Toggle Visibility",
                                                                    tint = EvaColors.TextSecondary,
                                                                    modifier = Modifier.size(17.dp)
                                                                )
                                                            }
                                                            IconButton(onClick = { copySecretToClipboard(context, "Password", p.password, true) }, modifier = Modifier.size(30.dp)) {
                                                                Icon(Icons.Rounded.ContentCopy, "Copy Password", tint = EvaColors.TextPrimary, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }

                                                    if (p.notes.isNotBlank()) {
                                                        Text(p.notes, color = EvaColors.TextMuted, fontSize = 11.5.sp)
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
private fun VaultPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) EvaColors.TextPrimary.copy(alpha = 0.18f) else EvaColors.EvaCard,
        border = BorderStroke(1.dp, if (selected) EvaColors.TextPrimary.copy(alpha = 0.5f) else EvaColors.BorderSubtle)
    ) {
        Text(
            label,
            color = if (selected) EvaColors.TextPrimary else EvaColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
