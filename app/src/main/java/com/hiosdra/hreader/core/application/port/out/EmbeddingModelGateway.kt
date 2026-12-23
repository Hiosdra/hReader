package com.hiosdra.hreader.core.application.port.out

interface EmbeddingModelGateway {
    fun isSupported(): Boolean

    fun isInstalled(): Boolean

    suspend fun download()
}

fun interface EmbeddingModelDownloadRequester {
    fun enqueueDownload()
}
