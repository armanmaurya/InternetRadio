package com.armanmaurya.internetradio.data.sync

import androidx.room.withTransaction
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.CloudResult
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.SyncRefusedEntity
import com.armanmaurya.internetradio.data.local.entity.SyncStateEntity
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.controller.ScheduleController
import com.armanmaurya.internetradio.domain.repository.ScheduleRepository
import com.armanmaurya.internetradio.domain.sync.StationSyncRules
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncChoice
import com.armanmaurya.internetradio.domain.sync.model.FirstSyncQuestion
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import com.armanmaurya.internetradio.data.local.entity.SyncExcludedEntity
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs the library with the account, following [StationSyncRules]. A request is stored before
 * it is sent and sent again unchanged until it is answered; each answer is saved in one database
 * transaction, so a crash at any point loses nothing and repeats nothing.
 */
@Singleton
class StationSyncRepositoryImpl @Inject constructor(
    private val cloudClient: CloudClient,
    private val sessionStore: SessionStore,
    private val database: RadioDatabase,
    private val scheduleRepository: ScheduleRepository,
    private val scheduleController: ScheduleController
) : StationSyncRepository {

    private val api = cloudClient.create<SyncApi>()
    private val mutex = Mutex()
    private val stationDao get() = database.stationDao
    private val syncDao get() = database.syncDao

    private data class Progress(
        val syncing: Boolean = false,
        val error: CloudError? = null,
        val question: FirstSyncQuestion? = null
    )

    private val progress = MutableStateFlow(Progress())

    /** Set by tests, so dates written to the database are known. */
    internal var now: () -> Long = System::currentTimeMillis

    private val settled: Flow<StationSyncState> = combine(
        sessionStore.session,
        sessionStore.stationSync,
        syncDao.lastSyncedAt(STATION_KIND),
        syncDao.refusedReasons(STATION_KIND),
        progress
    ) { session, enabled, lastSyncedAt, refused, progress ->
        if (!cloudClient.isAvailable || session == null || !enabled) StationSyncState.Off
        else StationSyncState.On(
            syncing = progress.syncing,
            lastSyncedAt = lastSyncedAt,
            error = progress.error,
            choice = progress.question,
            notSynced = refused.size,
            accountFull = LIBRARY_FULL in refused
        )
    }

    private val deviceOnlyIds: Flow<Set<String>> =
        syncDao.excludedFlow(STATION_KIND).map { rows -> rows.map { it.id }.toSet() }

    override val state: Flow<StationSyncState> =
        combine(settled, stationDao.getFavoritesByCustomOrder(), deviceOnlyIds) { state, stations, deviceOnly ->
            if (state !is StationSyncState.On) state
            else state.copy(
                unsyncable = stations.count { !StationSyncRules.isSyncable(it.stationUuid) && it.stationUuid !in deviceOnly }
            )
        }

    override val stationStatuses: Flow<Map<String, StationSyncStatus>> = combine(
        settled,
        stationDao.getFavoritesByCustomOrder(),
        syncDao.copyFlow(STATION_KIND),
        syncDao.refusedFlow(STATION_KIND),
        deviceOnlyIds
    ) { state, stations, copy, refused, deviceOnly ->
        if (state !is StationSyncState.On) return@combine emptyMap()
        val copies = copy.associate { it.id to it.toSyncItem() }
        val reasons = refused.associate { it.id to it.reason }
        stations.associate { station ->
            val item = station.toSyncItem()
            station.stationUuid to StationSyncRules.status(
                item, copies[item.id], reasons[item.id], item.id in deviceOnly
            )
        }
    }

    override suspend fun setDeviceOnly(stationId: String, deviceOnly: Boolean) {
        mutex.withLock {
            database.withTransaction {
                if (deviceOnly) {
                    // Only an account this device syncs with has a copy to remove.
                    val onAccount = syncDao.getState(STATION_KIND) != null && copy()[stationId] != null
                    syncDao.upsertExcluded(SyncExcludedEntity(STATION_KIND, stationId, removeFromAccount = onAccount))
                } else {
                    syncDao.deleteExcluded(STATION_KIND, stationId)
                }
            }
        }
        // The library didn't change, so nothing else would send this.
        sync()
    }

    override suspend fun disconnect() {
        // Waits for a sync in progress, so it can't write anything back afterwards.
        mutex.withLock { database.withTransaction { forget() } }
        progress.value = Progress()
    }

    override suspend fun fixIds(): StationSyncResult {
        mutex.withLock { renameUnsyncable() }
        return sync()
    }

    private suspend fun renameUnsyncable() {
        database.withTransaction {
            val taken = stationDao.getAllStations().map { it.stationUuid }.toMutableSet()
            for (station in stationDao.getAllFavoriteEntities()) {
                val old = station.stationUuid
                if (StationSyncRules.isSyncable(old)) continue
                // An uppercase UUID only needs lowercasing; anything else gets a new one.
                val lower = old.lowercase()
                val new = if (StationSyncRules.isSyncable(lower) && lower !in taken) lower
                else UUID.randomUUID().toString()
                syncDao.changeStationId(old, new)
                taken += new
            }
        }
    }

    override suspend fun setEnabled(enabled: Boolean) {
        sessionStore.setStationSync(enabled)
        if (!enabled) disconnect()
    }

    override suspend fun sync(onlyIfChanged: Boolean): StationSyncResult = exclusive { syncLocked(onlyIfChanged) }

    override suspend fun choose(choice: FirstSyncChoice): StationSyncResult = exclusive {
        val accountId = accountId() ?: return@exclusive StationSyncResult.Off
        val account = when (val result = send(firstRequest())) {
            is Sent.Answer -> result.response
            is Sent.Error -> return@exclusive StationSyncResult.Failed(result.error)
        }
        removeSchedules(startWith(accountId, account, choice))
        syncLocked(onlyIfChanged = false)
    }

    /** Runs one sync at a time, and shows its progress. */
    private suspend fun exclusive(block: suspend () -> StationSyncResult): StationSyncResult = mutex.withLock {
        if (accountId() == null) return StationSyncResult.Off
        progress.update { it.copy(syncing = true) }
        val result = try {
            block()
        } finally {
            progress.update { it.copy(syncing = false) }
        }
        progress.update {
            when (result) {
                is StationSyncResult.Failed -> it.copy(error = result.error)
                is StationSyncResult.NeedsChoice -> it.copy(error = null, question = result.question)
                else -> it.copy(error = null, question = null)
            }
        }
        result
    }

    /** The account to sync with, or null when sync can't run. */
    private suspend fun accountId(): String? {
        if (!cloudClient.isAvailable || !sessionStore.stationSync.first()) return null
        val session = sessionStore.session.first() ?: return null
        return session.accountId.takeIf { session.token != null }
    }

    private suspend fun syncLocked(onlyIfChanged: Boolean): StationSyncResult {
        val accountId = accountId() ?: return StationSyncResult.Off
        val state = syncDao.getState(STATION_KIND)
        if (state == null || state.accountId != accountId) {
            // Never synced with this account: whatever was kept for another one doesn't apply.
            if (state != null) forget()
            // Waiting for the user's answer: editing the library meanwhile doesn't ask the server again.
            if (onlyIfChanged && state == null) progress.value.question?.let { return StationSyncResult.NeedsChoice(it) }
            val account = when (val result = send(firstRequest())) {
                is Sent.Answer -> result.response
                is Sent.Error -> return StationSyncResult.Failed(result.error)
            }
            val library = syncLibrary(excluded())
            if (StationSyncRules.needsChoice(library, account)) {
                val removed = account.removed.toSet()
                val accountIds = account.stations.map { it.id }.toSet()
                return StationSyncResult.NeedsChoice(
                    FirstSyncQuestion(
                        accountStations = account.stations.size,
                        deviceStations = library.size,
                        removedByAdd = library.count { it.id in removed && it.id !in accountIds }
                    )
                )
            }
            removeSchedules(startWith(accountId, account, FirstSyncChoice.ADD))
        }

        // Each round sends one batch; the first also fetches what changed elsewhere.
        repeat(MAX_ROUNDS) { round ->
            val request = nextRequest(skipIfNothing = onlyIfChanged || round > 0)
                ?: return StationSyncResult.Synced
            when (val result = send(request)) {
                is Sent.Error -> return StationSyncResult.Failed(result.error)
                is Sent.Answer -> removeSchedules(save(request, result.response))
            }
            if (SyncJson.changesOf(request).isEmpty()) return StationSyncResult.Synced
        }
        return StationSyncResult.Synced
    }

    /**
     * The stored request if one is unanswered, or a new one with the next changes. Null when
     * [skipIfNothing] and there is nothing to send.
     */
    private suspend fun nextRequest(skipIfNothing: Boolean): String? {
        val state = syncDao.getState(STATION_KIND) ?: return null
        state.pendingRequest?.let { pending ->
            // Left from an earlier login: the server numbers each login's requests from 1.
            val batch = SyncJson.batchOf(pending)
            if (batch == sessionStore.lastBatch()) return pending
            val renumbered = SyncJson.renumber(pending, sessionStore.nextBatch())
            syncDao.upsertState(state.copy(pendingRequest = renumbered))
            return renumbered
        }
        val changes = database.withTransaction {
            syncDao.deleteOrphanedStationExclusions()
            stationDao.fillMissingAddedAt(now())
            val fixes = StationSyncRules.positionFixes(library())
            fixes.forEach { (id, position) -> stationDao.updatePosition(id, position) }
            val excluded = excluded()
            StationSyncRules.changes(syncLibrary(excluded), copy(excluded))
        }
        val refused = syncDao.getRefused(STATION_KIND).map { RefusedChange(it.id, it.op, it.reason, it.dataHash) }
        val batch = StationSyncRules.nextBatch(changes, refused, SyncJson::size)
        if (batch.isEmpty()) return if (skipIfNothing) null else SyncJson.request(state.since, 0, emptyList())
        val request = SyncJson.request(state.since, sessionStore.nextBatch(), batch)
        syncDao.upsertState(state.copy(pendingRequest = request))
        return request
    }

    private sealed interface Sent {
        data class Answer(val response: SyncResponse) : Sent
        data class Error(val error: CloudError) : Sent
    }

    private suspend fun send(request: String): Sent {
        val body = request.toRequestBody(JSON)
        return when (val result = cloudClient.call { api.sync(body) }) {
            is CloudResult.Success ->
                SyncJson.response(result.value)?.let { Sent.Answer(it) } ?: Sent.Error(CloudError.Server)
            is CloudResult.Rejected -> {
                // The server will never take this request; sending it again would block sync.
                syncDao.getState(STATION_KIND)?.let { syncDao.upsertState(it.copy(pendingRequest = null)) }
                Sent.Error(CloudError.Server)
            }
            is CloudResult.Failed -> Sent.Error(result.error)
        }
    }

    private fun firstRequest() = SyncJson.request(since = 0, batch = 0, changes = emptyList())

    /**
     * Saves an answer: the library, the copy, refusals and the new version, all at once. Returns
     * the stations it removed from the library.
     */
    private suspend fun save(request: String, response: SyncResponse): List<String> = database.withTransaction {
        val state = syncDao.getState(STATION_KIND) ?: return@withTransaction emptyList()
        val excluded = excluded()
        val merge = StationSyncRules.merge(
            syncLibrary(excluded), copy(excluded), SyncJson.changesOf(request), response, SyncJson.sinceOf(request)
        )
        // Sync never changes a station kept on this device only, even when the account has its own.
        val deletes = merge.libraryDeletes.filter { it !in excluded }
        writeLibrary(merge.libraryWrites.filter { it.id !in excluded }, deletes)
        if (merge.replaceCopy) syncDao.clearCopy(STATION_KIND)
        syncDao.upsertCopy(merge.copy.map { (id, item) -> copyEntity(id, item) })
        val copy = copy()
        val removed = excluded.filter { (id, remove) -> remove && copy[id] == null }.keys
        if (removed.isNotEmpty()) syncDao.settleExcluded(STATION_KIND, removed.toList())
        if (merge.clearLibraryFull) {
            syncDao.deleteRefused(
                STATION_KIND,
                syncDao.getRefused(STATION_KIND).filter { it.reason == LIBRARY_FULL }.map { it.id }
            )
        }
        if (merge.clearRefused.isNotEmpty()) syncDao.deleteRefused(STATION_KIND, merge.clearRefused)
        syncDao.upsertRefused(merge.refused.map { SyncRefusedEntity(STATION_KIND, it.id, it.op, it.reason, it.hash) })
        syncDao.upsertState(state.copy(since = merge.since, pendingRequest = null, lastSyncedAt = now()))
        deletes
    }

    /** The first sync with an account, from its whole library. Returns the stations it removed. */
    private suspend fun startWith(accountId: String, account: SyncResponse, choice: FirstSyncChoice): List<String> =
        database.withTransaction {
            forget()
            val excluded = excluded()
            val first = StationSyncRules.firstSync(syncLibrary(excluded), account, choice)
            val deletes = first.libraryDeletes.filter { it !in excluded }
            writeLibrary(first.libraryWrites.filter { it.id !in excluded }, deletes)
            syncDao.upsertCopy(first.copy.map { (id, item) -> copyEntity(id, item) })
            syncDao.upsertState(SyncStateEntity(STATION_KIND, accountId, since = first.since, lastSyncedAt = now()))
            deletes
        }

    /** Schedules only use library stations, as when the user removes a station by hand. */
    private suspend fun removeSchedules(removed: List<String>) {
        for (stationUuid in removed) {
            scheduleRepository.getSchedulesForStation(stationUuid).forEach { scheduleController.cancel(it.id) }
            scheduleRepository.deleteSchedulesForStation(stationUuid)
        }
    }

    private suspend fun forget() {
        syncDao.clearCopy(STATION_KIND)
        syncDao.clearRefused(STATION_KIND)
        syncDao.clearState(STATION_KIND)
        // An account synced later never had these removed from it, so it keeps them.
        syncDao.settleExcluded(STATION_KIND)
    }

    private suspend fun writeLibrary(writes: List<SyncItem>, deletes: List<String>) {
        for (item in writes) {
            if (stationDao.getStationById(item.id) != null) stationDao.updateSynced(item.toSyncUpdate())
            else stationDao.insertStation(item.toNewEntity())
        }
        deletes.forEach { stationDao.deleteStationById(it) }
    }

    private suspend fun library(): List<SyncItem> = stationDao.getAllFavoriteEntities().map { it.toSyncItem() }

    private suspend fun copy(): Map<String, SyncItem?> =
        syncDao.getCopy(STATION_KIND).associate { it.id to it.toSyncItem() }

    /** Stations kept on this device only, each with whether the account still has to lose it. */
    private suspend fun excluded(): Map<String, Boolean> =
        syncDao.getExcluded(STATION_KIND).associate { it.id to it.removeFromAccount }

    /** The library as sync sees it: without stations kept on this device only. */
    private suspend fun syncLibrary(excluded: Map<String, Boolean>): List<SyncItem> =
        library().filter { it.id !in excluded }

    /**
     * The copy as sync sees it: a station kept on this device only drops out once the account
     * lost it, so the account adding it again later isn't removed again.
     */
    private suspend fun copy(excluded: Map<String, Boolean>): Map<String, SyncItem?> =
        copy().filterKeys { id -> excluded[id] ?: true }

    private companion object {
        val JSON = "application/json".toMediaType()
        val LIBRARY_FULL = StationSyncRules.LIBRARY_FULL

        /** Enough for a whole library of 2,000 stations in batches of 500, with room to spare. */
        const val MAX_ROUNDS = 10
    }
}
