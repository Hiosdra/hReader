package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.curation.CurationState
import kotlinx.coroutines.flow.Flow

interface CurationStore {
    fun current(): CurationState
    fun observe(): Flow<CurationState>
    fun update(transform: (CurationState) -> CurationState): CurationState
}
