package com.hiosdra.hreader.adapter.backup

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.hiosdra.hreader.core.application.usecase.settings.BackupFile
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class DriveFolder(context: Context, email: String) : BackupFolder {
    private val token = checkNotNull(
        Tasks.await(
            Identity.getAuthorizationClient(context).authorize(
                AuthorizationRequest.builder()
                    .setAccount(Account(email, "com.google"))
                    .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
                    .build()
            ), 60, TimeUnit.SECONDS
        ).accessToken
    )

    private fun execute(request: Request.Builder): ByteArray {
        val call = client.newCall(request.header("Authorization", "Bearer $token").build())
        return call.execute().use {
            if (!it.isSuccessful) throw IOException("Drive HTTP ${it.code}")
            it.body.byteStream().readArchive()
        }
    }

    private fun json(request: Request.Builder) = JSONObject(execute(request).decodeToString())

    private fun find(query: String): List<BackupFile> = buildList {
        var next = ""
        do {
            val url = files.toHttpUrl().newBuilder()
                .addQueryParameter("q", "trashed = false and $query")
                .addQueryParameter("fields", "nextPageToken,files(id,name)")
                .apply { if (next.isNotEmpty()) addQueryParameter("pageToken", next) }
                .build()
            val page = json(Request.Builder().url(url))
            val items = page.getJSONArray("files")
            for (index in 0 until items.length()) {
                val item = items.getJSONObject(index)
                add(BackupFile(item.getString("id"), item.getString("name")))
            }
            next = page.optString("nextPageToken")
        } while (next.isNotEmpty())
    }

    private val folders by lazy {
        find("name = 'hReader Backups' and mimeType = 'application/vnd.google-apps.folder'")
    }

    override fun list() = folders.flatMap { find("'${it.id}' in parents") }

    override fun write(name: String, data: ByteArray): String {
        val folder = folders.firstOrNull()?.id ?: json(
            Request.Builder().url(files).post(
                JSONObject().put("name", "hReader Backups").put("mimeType", "application/vnd.google-apps.folder")
                    .toString().toRequestBody(jsonType)
            )
        ).getString("id")
        val metadata = JSONObject().put("name", name).put("parents", JSONArray().put(folder))
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody(jsonType))
            .addPart(data.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        return json(Request.Builder().url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
            .post(body)).getString("id")
    }

    override fun read(id: String) = execute(Request.Builder().url("$files/$id?alt=media"))

    override fun delete(id: String) {
        execute(Request.Builder().url("$files/$id").delete())
    }

    private companion object {
        const val files = "https://www.googleapis.com/drive/v3/files"
        val jsonType = "application/json".toMediaType()
        val client by lazy { OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build() }
    }
}
