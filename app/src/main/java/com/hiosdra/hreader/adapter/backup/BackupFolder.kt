package com.hiosdra.hreader.adapter.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.hiosdra.hreader.core.application.usecase.settings.BackupFile
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal interface BackupFolder {
    fun list(): List<BackupFile>
    fun write(name: String, data: ByteArray): String
    fun read(id: String): ByteArray
    fun delete(id: String)
}

internal fun InputStream.readArchive(): ByteArray = use {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(output.size() + n <= SettingsArchive.LIMIT)
        output.write(buffer, 0, n)
    }
    output.toByteArray()
}

internal class LocalFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private val root = DocumentsContract.getTreeDocumentId(tree)
    private fun document(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    override fun list(): List<BackupFile> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val fields = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        return checkNotNull(resolver.query(children, fields, null, null, null)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(BackupFile(cursor.getString(0), cursor.getString(1).orEmpty()))
            }
        }
    }

    override fun write(name: String, data: ByteArray): String {
        val uri = checkNotNull(DocumentsContract.createDocument(resolver, document(root), "application/octet-stream", name))
        checkNotNull(resolver.openOutputStream(uri)).use { it.write(data) }
        return DocumentsContract.getDocumentId(uri)
    }

    override fun read(id: String) = checkNotNull(resolver.openInputStream(document(id))).readArchive()

    override fun delete(id: String) {
        check(DocumentsContract.deleteDocument(resolver, document(id)))
    }
}
