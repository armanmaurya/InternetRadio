package com.armanmaurya.internetradio.ui.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.StationField
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Whose version of a station to keep. For one removed elsewhere, the account's means removing it here too. */
enum class ReviewSide { DEVICE, ACCOUNT }

/** The side chosen for the whole station, or null when its details come from both. */
val ConflictChoice.side: ReviewSide?
    get() = when (val conflict = conflict) {
        is SyncConflict.Removed -> if (remove) ReviewSide.ACCOUNT else ReviewSide.DEVICE
        is SyncConflict.Changed -> when {
            fromAccount.isEmpty() -> ReviewSide.DEVICE
            fromAccount.containsAll(conflict.fields) -> ReviewSide.ACCOUNT
            else -> null
        }
    }

/** Backs the review of stations that changed both here and on the account. */
@HiltViewModel
class SyncReviewViewModel @Inject constructor(
    private val syncRepository: StationSyncRepository
) : ViewModel() {

    private val picked = MutableStateFlow(emptyMap<String, ConflictChoice>())

    /** One for each station to review, or null until they are read. This device's version is preselected. */
    val choices: StateFlow<List<ConflictChoice>?> = combine(syncRepository.conflicts, picked) { conflicts, picked ->
        conflicts.map { conflict -> picked[conflict.id]?.appliedTo(conflict) ?: ConflictChoice(conflict) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _applying = MutableStateFlow(false)
    val applying: StateFlow<Boolean> = _applying.asStateFlow()

    /** The same choice for the station as it is now, or null if the user chose while seeing another version. */
    private fun ConflictChoice.appliedTo(now: SyncConflict): ConflictChoice? {
        val shown = conflict
        val same = when (now) {
            is SyncConflict.Changed -> shown is SyncConflict.Changed && shown.account == now.account && shown.fields == now.fields
            is SyncConflict.Removed -> shown is SyncConflict.Removed
        }
        return if (same) copy(conflict = now) else null
    }

    fun choose(id: String, side: ReviewSide) = pick({ it.conflict.id == id }) { it.conflict.from(side) }

    /** Chooses for every station that was removed elsewhere, or for every one that was changed. */
    fun chooseForAll(removed: Boolean, side: ReviewSide) =
        pick({ (it.conflict is SyncConflict.Removed) == removed }) { it.conflict.from(side) }

    fun toggleDetail(id: String, field: StationField) = pick({ it.conflict.id == id }) {
        it.copy(fromAccount = if (field in it.fromAccount) it.fromAccount - field else it.fromAccount + field)
    }

    private fun SyncConflict.from(side: ReviewSide): ConflictChoice {
        val account = side == ReviewSide.ACCOUNT
        return when (this) {
            is SyncConflict.Changed -> ConflictChoice(this, fromAccount = if (account) fields.toSet() else emptySet())
            is SyncConflict.Removed -> ConflictChoice(this, remove = account)
        }
    }

    private fun pick(which: (ConflictChoice) -> Boolean, change: (ConflictChoice) -> ConflictChoice) {
        val changed = choices.value.orEmpty().filter(which).map(change)
        picked.update { it + changed.associateBy { choice -> choice.conflict.id } }
    }

    /** Settles everything as chosen. What the account changed in this very moment stays to be reviewed. */
    fun apply() {
        val chosen = choices.value ?: return
        if (!_applying.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                syncRepository.resolve(chosen)
            } finally {
                _applying.value = false
            }
        }
    }
}
