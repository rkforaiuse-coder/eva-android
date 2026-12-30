package com.rushikesh.eva.phone

import android.content.Context
import android.os.Environment
import android.provider.ContactsContract
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

object CallsSyncHelper {
    private val client = com.rushikesh.eva.network.EgAuth.newClientBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    suspend fun syncPhonebook(context: Context, baseUrl: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JsonArray()
            val seen = HashSet<String>()
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            cursor?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext()) {
                    val name = c.getString(nameIdx)?.trim().orEmpty()
                    val num = c.getString(numIdx)?.trim().orEmpty()
                    val key = "${name.lowercase()}|${num.replace(Regex("\\D+"), "")}"
                    if (name.isNotEmpty() && num.isNotEmpty() && seen.add(key)) {
                        val obj = JsonObject()
                        obj.addProperty("name", name)
                        obj.addProperty("phone", num)
                        arr.add(obj)
                    }
                }
            }
            val payload = JsonObject().apply { add("contacts", arr) }
            val body = gson.toJson(payload).toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/calls/contacts/sync")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val js = gson.fromJson(resp.body?.string().orEmpty(), JsonObject::class.java)
                js?.get("synced")?.asInt ?: arr.size()
            }
        }
    }

    suspend fun scanAndUploadRecordings(context: Context, baseUrl: String, maxFiles: Int = 5): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = context.getSharedPreferences("eva_calls_sync", Context.MODE_PRIVATE)
                val uploaded = prefs.getStringSet("uploaded_keys", emptySet())?.toMutableSet() ?: mutableSetOf()

                val root = Environment.getExternalStorageDirectory()
                val dirs = listOf(
                    File(root, "Music/Recordings/Call Recordings"),
                    File(root, "Recordings/Call Recordings"),
                    File(root, "Recordings/Call"),
                    File(root, "Call"),
                    File(root, "MIUI/sound_recorder/call_rec")
                ).filter { it.exists() && it.isDirectory }

                val exts = setOf("m4a", "mp3", "amr", "aac", "wav", "ogg", "3gp")
                val candidates = dirs.flatMap { d ->
                    d.listFiles()?.filter { f ->
                        f.isFile && f.length() > 2048 && f.extension.lowercase() in exts
                    }.orEmpty()
                }.sortedByDescending { it.lastModified() }

                var count = 0
                for (f in candidates) {
                    if (count >= maxFiles) break
                    val fkey = "${f.name}_${f.length()}"
                    if (fkey in uploaded) continue

                    val mime = when (f.extension.lowercase()) {
                        "mp3" -> "audio/mpeg"
                        "wav" -> "audio/wav"
                        "ogg" -> "audio/ogg"
                        "amr" -> "audio/amr"
                        else -> "audio/mp4"
                    }
                    val callerHint = f.nameWithoutExtension
                        .replace(Regex("[-_]+"), " ")
                        .replace(Regex("\\d{6,}"), "")
                        .trim()
                    val phoneGuess = Regex("\\+?\\d{10,13}").find(f.nameWithoutExtension)?.value.orEmpty()

                    val multipart = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("audio", f.name, f.asRequestBody(mime.toMediaType()))
                        .addFormDataPart("phone", phoneGuess)
                        .addFormDataPart("caller_hint", callerHint)
                        .addFormDataPart("call_ts", (f.lastModified() / 1000.0).toString())
                        .build()

                    val req = Request.Builder()
                        .url("${baseUrl.trimEnd('/')}/api/calls/ingest")
                        .post(multipart)
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            uploaded.add(fkey)
                            count++
                        }
                    }
                }
                prefs.edit().putStringSet("uploaded_keys", uploaded).apply()
                count
            }
        }
}
