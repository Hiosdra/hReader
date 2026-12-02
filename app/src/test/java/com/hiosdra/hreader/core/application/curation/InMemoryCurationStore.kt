package com.hiosdra.hreader.core.application.curation

import com.hiosdra.hreader.core.application.port.out.CurationStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

internal class InMemoryCurationStore(initial: CurationState = CurationState()) : CurationStore {
    private val state = MutableStateFlow(initial)

    override fun current(): CurationState = state.value

    override fun observe(): Flow<CurationState> = state

    override fun update(transform: (CurationState) -> CurationState): CurationState {
        state.value = transform(state.value)
        return state.value
    }
}
