package com.hiosdra.hreader.presentation.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hiosdra.hreader.core.application.usecase.settings.LocalNetworkAccessUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class LocalNetworkAccessViewModel(private val access: LocalNetworkAccessUseCase) : ViewModel() {
    private val _isMissing = MutableStateFlow(false)
    val isMissing: StateFlow<Boolean> = _isMissing.asStateFlow()

    fun refresh() {
        viewModelScope.launch { _isMissing.value = access.isMissingForConfiguredServer() }
    }
}
