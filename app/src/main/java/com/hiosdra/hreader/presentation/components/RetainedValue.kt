package com.hiosdra.hreader.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

private class RetainedValue<T : Any>(var value: T?)

@Composable
internal fun <T : Any> rememberLastNonNull(value: T?): T? {
    val retained = remember { RetainedValue(value) }
    if (value != null) retained.value = value
    return retained.value
}
