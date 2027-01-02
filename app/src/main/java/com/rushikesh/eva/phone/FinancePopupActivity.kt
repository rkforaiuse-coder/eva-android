package com.rushikesh.eva.phone

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.rushikesh.eva.data.SettingsStore
import com.rushikesh.eva.network.EgAuth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream

class FinancePopupActivity : Activity() {

    private lateinit var noteInput: EditText
    private lateinit var billBtn: Button
    private var txId: String = ""
    private var merchantKey: String = ""
    private var receiptB64: String = ""

    companion object {
        private const val REQ_SPEECH = 701
        private const val REQ_IMAGE = 702
        private const val PREFS_NAME = "guru_finance_last_notes"
        const val EXTRA_TX_ID = "tx_id"
        const val EXTRA_AMOUNT = "amount"
        const val EXTRA_MERCHANT = "merchant"
        const val EXTRA_TX_TYPE = "tx_type"

        private val QUICK_OPTIONS = listOf(
            "Petrol / CNG",
            "Groceries & Milk",
            "Food & Snacks",
            "Chaha / Nashta",
            "Bills & Recharge",
            "Medical & Pharmacy",
            "Vehicle Maintenance",
            "Shopping",
            "Family / Home",
            "Other"
        )

        fun launch(context: Context, txId: String, amount: Double, merchant: String, txType: String) {
            if (txId.isBlank()) return
            val i = Intent(context, FinancePopupActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_TX_ID, txId)
                putExtra(EXTRA_AMOUNT, amount)
                putExtra(EXTRA_MERCHANT, merchant)
                putExtra(EXTRA_TX_TYPE, txType)
            }
            runCatching { context.startActivity(i) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        txId = intent.getStringExtra(EXTRA_TX_ID).orEmpty()
        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
        val merchant = intent.getStringExtra(EXTRA_MERCHANT).orEmpty().ifBlank { "UPI" }
        val txType = intent.getStringExtra(EXTRA_TX_TYPE).orEmpty().ifBlank { "expense" }
        merchantKey = merchant.trim().lowercase()

        if (txId.isBlank()) {
            finish()
            return
        }

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedNote = if (merchantKey.isNotEmpty() && merchantKey != "unknown" && merchantKey != "upi") {
            prefs.getString("note_$merchantKey", "").orEmpty()
        } else ""

        val dp = resources.displayMetrics.density
        fun Int.dp() = (this * dp).toInt()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#99000000"))
            setOnClickListener { finish() }
        }

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#141923"))
            cornerRadius = 20.dp().toFloat()
            setStroke(1.dp(), Color.parseColor("#334155"))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(20.dp(), 18.dp(), 20.dp(), 18.dp())
            isClickable = true
        }

        val title = TextView(this).apply {
            text = "Guru Finance • ₹${amount.toLong()}"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val verb = if (txType.equals("income", true)) "aale" else "spend zale"
        val subtitle = TextView(this).apply {
            text = "$merchant ($verb)\nHe kashyasathi hote?"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
            setPadding(0, 6.dp(), 0, 10.dp())
        }

        // Single Unified Input Container: [ EditText | ▼ Dropdown | 🎤 Speak ]
        val unifiedBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = 14.dp().toFloat()
            setStroke(1.dp(), Color.parseColor("#475569"))
        }

        val unifiedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = unifiedBg
            setPadding(12.dp(), 4.dp(), 6.dp(), 4.dp())
        }

        noteInput = EditText(this).apply {
            hint = "Type, ▼ select, or 🎤 speak..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 14.5f
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(2.dp(), 10.dp(), 6.dp(), 10.dp())
            if (savedNote.isNotEmpty()) {
                setText(savedNote)
                setSelection(savedNote.length)
            }
        }

        val dropBtn = TextView(this).apply {
            text = "▼"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(10.dp(), 8.dp(), 10.dp(), 8.dp())
            setOnClickListener { anchor ->
                val menu = PopupMenu(this@FinancePopupActivity, anchor)
                QUICK_OPTIONS.forEachIndexed { idx, label -> menu.menu.add(0, idx, idx, label) }
                menu.setOnMenuItemClickListener { item ->
                    val picked = QUICK_OPTIONS[item.itemId]
                    noteInput.setText(picked)
                    noteInput.setSelection(picked.length)
                    true
                }
                menu.show()
            }
        }

        val micBtn = TextView(this).apply {
            text = "🎤"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(8.dp(), 8.dp(), 8.dp(), 8.dp())
            setOnClickListener { startVoiceInput() }
        }

        unifiedRow.addView(noteInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        unifiedRow.addView(dropBtn)
        unifiedRow.addView(micBtn)

        // Optional Bill Image Button
        val billBg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E293B"))
            cornerRadius = 12.dp().toFloat()
            setStroke(1.dp(), Color.parseColor("#334155"))
        }
        billBtn = Button(this).apply {
            text = "📷 Add Bill Image (Optional)"
            isAllCaps = false
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            background = billBg
            setPadding(12.dp(), 9.dp(), 12.dp(), 9.dp())
            setOnClickListener { pickBillImage() }
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12.dp(), 0, 0)
        }

        fun styledBtn(label: String, bgHex: String, textHex: String = "#FFFFFF"): Button {
            val bg = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 12.dp().toFloat()
            }
            return Button(this).apply {
                text = label
                isAllCaps = false
                setTextColor(Color.parseColor(textHex))
                textSize = 14f
                background = bg
                setPadding(12.dp(), 10.dp(), 12.dp(), 10.dp())
            }
        }

        val skipBtn = styledBtn("Skip", "#334155", "#CBD5E1").apply {
            setOnClickListener { finish() }
        }
        val saveBtn = styledBtn("Save", "#0EA5E9").apply {
            setOnClickListener {
                val txt = noteInput.text.toString().trim()
                if (txt.isEmpty()) {
                    Toast.makeText(this@FinancePopupActivity, "Note taka, ▼ select kara kinva 🎤 bola", Toast.LENGTH_SHORT).show()
                } else {
                    if (merchantKey.isNotEmpty() && merchantKey != "unknown" && merchantKey != "upi") {
                        prefs.edit().putString("note_$merchantKey", txt).apply()
                    }
                    isEnabled = false
                    text = "Saving..."
                    submitClarification(txt)
                }
            }
        }

        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8.dp() }
        val lpLast = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        btnRow.addView(skipBtn, lp)
        btnRow.addView(saveBtn, lpLast)

        card.addView(title)
        card.addView(subtitle)
        if (savedNote.isNotEmpty()) {
            val hintTag = TextView(this).apply {
                text = "Last note pre-filled (editable)"
                setTextColor(Color.parseColor("#34D399"))
                textSize = 11.5f
                setPadding(2.dp(), 0, 0, 6.dp())
            }
            card.addView(hintTag)
        }
        card.addView(unifiedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 10.dp()
        })
        card.addView(billBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val cardLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply {
            marginStart = 22.dp()
            marginEnd = 22.dp()
        }
        root.addView(card, cardLp)
        setContentView(root)
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "mr-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "He kashyasathi spend kele? Bola...")
        }
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SPEECH)
        }.onFailure {
            Toast.makeText(this, "Voice input available nahiye", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickBillImage() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(intent, "Select Bill Image"), REQ_IMAGE)
        }.onFailure {
            Toast.makeText(this, "Image picker available nahiye", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SPEECH && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty().trim()
            if (spoken.isNotEmpty()) {
                noteInput.setText(spoken)
                noteInput.setSelection(spoken.length)
            }
        } else if (requestCode == REQ_IMAGE && resultCode == RESULT_OK) {
            val uri: Uri? = data?.data
            if (uri != null) {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        if (bmp != null) {
                            val maxDim = 1024
                            val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
                            val resized = if (scale < 1f) {
                                Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                            } else bmp
                            val out = ByteArrayOutputStream()
                            resized.compress(Bitmap.CompressFormat.JPEG, 75, out)
                            receiptB64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            billBtn.text = "✅ Bill Image Attached (Tap to change)"
                            billBtn.setTextColor(Color.parseColor("#34D399"))
                        }
                    }
                }.onFailure {
                    Toast.makeText(this, "Image load failed", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun submitClarification(noteText: String) {
        val ctx = applicationContext
        Thread {
            val resultMsg = runCatching {
                val base = runBlocking { SettingsStore(ctx).settingsFlow.first().cleanWorkerUrl().trimEnd('/') }
                val payload = JsonObject().apply {
                    addProperty("note", noteText)
                    addProperty("category", "")
                    addProperty("learn", true)
                    if (receiptB64.isNotEmpty()) addProperty("receipt_b64", receiptB64)
                }.toString()
                val req = Request.Builder()
                    .url("$base/api/finance/tx/$txId/clarify")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                EgAuth.newClientBuilder().build().newCall(req).execute().use { r ->
                    if (r.isSuccessful) {
                        val js = Gson().fromJson(r.body?.string().orEmpty(), JsonObject::class.java)
                        val cat = js?.get("category")?.asString.orEmpty().ifBlank { "Saved" }
                        "Saved: $noteText ($cat)"
                    } else {
                        "Save failed (${r.code})"
                    }
                }
            }.getOrElse { "Network error: ${it.message}" }

            runOnUiThread {
                Toast.makeText(this@FinancePopupActivity, resultMsg, Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }
}
