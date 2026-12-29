package com.armanmaurya.internetradio.data.sync

import androidx.room.withTransaction
import com.armanmaurya.internetradio.data.cloud.CloudClient
import com.armanmaurya.internetradio.data.cloud.CloudResult
import com.armanmaurya.internetradio.data.cloud.SessionStore
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.SyncConflictEntity
import com.armanmaurya.internetradio.data.local.entity.SyncRefusedEntity
import com.armanmaurya.internetradio.data.local.entity.SyncStateEntity
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.armanmaurya.internetradio.domain.controller.ScheduleController
import com.armanmaurya.internetradio.domain.repository.ScheduleRepository
import com.armanmaurya.internetradio.domain.sync.StationSyncRules
import com.armanmaurya.internetradio.domain.sync.model.ConflictChoice
import com.armanmaurya.internetradio.domain.sync.model.OpenConflict
import com.armanmaurya.internetradio.domain.sync.model.RefusedChange
import com.armanmaurya.internetradio.domain.sync.model.StationSyncResult
import com.armanmaurya.internetradio.domain.sync.model.StationSyncState
import com.armanmaurya.internetradio.domain.sync.model.SyncChange
import com.armanmaurya.internetradio.domain.sync.model.SyncConflict
import com.armanmaurya.internetradio.domain.sync.model.SyncItem
import com.armanmaurya.internetradio.domain.sync.model.SyncResponse
import com.armanmaurya.internetradio.domain.sync.model.TrackChange
import com.armanmaurya.internetradio.domain.sync.repository.StationSyncRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import com.armanmaurya.internetradio.domain.sync.model.StationSyncStatus
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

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
    private val songs = TrackSyncStore(database)

    private data class Progress(
        val syncing: Boolean = false,
        val error: CloudError? = null
    )

    private val progress = MutableStateFlow(Progress())

    private val askNow = Channel<Unit>(Channel.CONFLATED)
    override val reviewNow: Flow<Unit> = askNow.receiveAsFlow()

    /** Set by tests, so dates written to the database are known. */
    internal var now: () -> Long = System::currentTimeMillis

    private val settled: Flow<StationSyncState> = combine(
        sessionStore.session,
        sessionStore.stationSync,
        syncDao.lastSyncedAt(STATION_KIND),
        combine(
            syncDao.refusedReasons(STATION_KIND), syncDao.refusedReasons(TRACK_KIND), syncDao.conflictsFlow(), ::Triple
        ),
        progress
    ) { session, enabled, lastSyncedAt, (refused, refusedSongs, conflicts), progress ->
        if (!cloudClient.isAvailable || session == null || !enabled) StationSyncState.Off
        else StationSyncState.On(
            syncing = progress.syncing,
            lastSyncedAt = lastSyncedAt,
            error = progress.error,
            notSynced = refused.size,
            accountFull = LIBRARY_FULL in refused,
            songsNotSynced = refusedSongs.size,
            songsFull = LIBRARY_FULL in refusedSongs,
            conflicts = conflicts.size
        )
    }

    override val state: Flow<StationSyncState> =
        combine(settled, stationDao.getFavoritesByCustomOrder()) { state, stations ->
            if (state !is StationSyncState.On) state
            else state.copy(unsyncable = stations.count { !StationSyncRules.isSyncable(it.stationUuid) })
        }

    override val stationStatuses: Flow<Map<String, StationSyncStatus>> = combine(
        settled,
        stationDao.getFavoritesByCustomOrder(),
        syncDao.copyFlow(STATION_KIND),
        syncDao.refusedFlow(STATION_KIND),
        syncDao.conflictsFlow()
    ) { state, stations, copy, refused, conflicts ->
        if (state !is StationSyncState.On) return@combine emptyMap()
        val copies = copy.associate { it.id to it.toSyncItem() }
        val reasons = refused.associate { it.id to it.reason }
        val inConflict = conflicts.mapTo(HashSet()) { it.id }
        stations.associate { station ->
            val item = station.toSyncItem()
            item.id to StationSyncRules.status(item, copies[item.id], reasons[item.id], item.id in inConflict)
        }
    }

    override val conflicts: Flow<List<SyncConflict>> = combine(
        stationDao.getFavoritesByCustomOrder(),
        syncDao.copyFlow(STATION_KIND),
        syncDao.conflictsFlow(),
        database.starredTrackDao.countPerStationFlow()
    ) { stations, copy, conflicts, songs ->
        if (conflicts.isEmpty()) return@combine emptyList()
        StationSyncRules.describe(
            library = stations.map { it.toSyncItem() },
            copy = copy.associate { it.id to it.toSyncItem() },
            conflicts = conflicts.toOpenConflicts(),
            songs = songs.associate { it.stationUuid to it.count }
        )
    }

    override suspend fun resolve(choices: List<ConflictChoice>) {
        // Fits in between a request and its answer like any other change to the library.
        val removed = database.withTransaction {
            val settled = StationSyncRules.resolve(library(), copy(), openConflicts(), choices)
            settled.writes.forEach { stationDao.updateSynced(it.toSyncUpdate()) }
            settled.removes.forEach {
                database.starredTrackDao.deleteForStation(it)
                stationDao.deleteStationById(it)
            }
            saveConflicts(settled.conflicts)
            settled.removes
        }
        removeSchedules(removed)
    }

    override suspend fun isOn(): Boolean =
        cloudClient.isAvailable && sessionStore.session.first() != null && sessionStore.stationSync.first()

    override suspend fun disconnect() {
        // Waits for a sync in progress, so it can't write anything back afterwards.
        mutex.withLock {
            database.withTransaction { forget() }
            askNow.tryReceive()
        }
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

    /**
     * Runs one sync at a time, and shows its progress. A long first sync takes more requests than
     * the server allows in a minute, so when it asks for a short wait, the sync goes on after it.
     */
    private suspend fun exclusive(block: suspend () -> StationSyncResult): StationSyncResult {
        repeat(MAX_WAITS) {
            val result = once(block)
            val wait = shortWait(result) ?: return result
            progress.update { it.copy(syncing = true, error = null) }
            try {
                // Not holding the lock, so signing out doesn't have to wait.
                delay(wait)
            } finally {
                progress.update { it.copy(syncing = false) }
            }
        }
        return once(block)
    }

    private fun shortWait(result: StationSyncResult): Duration? =
        ((result as? StationSyncResult.Failed)?.error as? CloudError.TooManyRequests)
            ?.retryAfterSeconds?.seconds?.takeIf { it <= SHORT_WAIT }

    private suspend fun once(block: suspend () -> StationSyncResult): StationSyncResult = mutex.withLock {
        if (accountId() == null) return StationSyncResult.Off
        progress.update { it.copy(syncing = true) }
        val result = try {
            block()
        } finally {
            progress.update { it.copy(syncing = false) }
        }
        progress.update { it.copy(error = (result as? StationSyncResult.Failed)?.error) }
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
            val account = when (val result = send(firstRequest())) {
                is Sent.Answer -> result.response
                is Sent.Error -> return StationSyncResult.Failed(result.error)
            }
            startWith(accountId, account)
            if (openConflicts().isNotEmpty()) {
                askNow.trySend(Unit)
                return StationSyncResult.NeedsReview
            }
        }

        // Each round sends one batch; the first also fetches what changed elsewhere.
        repeat(MAX_ROUNDS) { round ->
            val request = nextRequest(skipIfNothing = onlyIfChanged || round > 0)
                ?: return upToDate()
            val waiting = openConflicts()
            when (val result = send(request)) {
                is Sent.Error -> return StationSyncResult.Failed(result.error)
                is Sent.Answer -> removeSchedules(save(request, result.response))
            }
            // An answer can end a conflict, and what waited for it can be sent then.
            if (SyncJson.changesOf(request).isEmpty() && openConflicts() == waiting) return upToDate()
        }
        return upToDate()
    }

    private suspend fun upToDate() =
        if (openConflicts().isEmpty()) StationSyncResult.Synced else StationSyncResult.NeedsReview

    /**
     * The stored request if one is unanswered, or a new one with the next changes. Null when
     * [skipIfNothing] and there is nothing to send, as while the user has conflicts to settle.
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
        val batch = database.withTransaction {
            stationDao.fillMissingAddedAt(now())
            val fixes = StationSyncRules.positionFixes(library())
            fixes.forEach { (id, position) -> stationDao.updatePosition(id, position) }
            val library = library()
            val copy = copy()
            // Some may be over, as the user edited or removed the station since.
            val conflicts = StationSyncRules.stillOpen(library, copy, openConflicts())
            saveConflicts(conflicts)
            if (conflicts.isNotEmpty()) return@withTransaction emptyList()
            val stationChanges = StationSyncRules.changes(library, copy)
            val changes = stationChanges + songs.changes(stationChanges)
            StationSyncRules.nextBatch(changes, refused(changes), SyncJson::size)
        }
        if (batch.isEmpty()) return if (skipIfNothing) null else SyncJson.request(state.since, 0, emptyList())
        val request = SyncJson.request(state.since, sessionStore.nextBatch(), batch)
        syncDao.upsertState(state.copy(pendingRequest = request))
        return request
    }

    /**
     * What the server refused of [changes]. Forgets the rest, such as a refused station that was
     * removed here since.
     */
    private suspend fun refused(changes: List<SyncChange>): List<RefusedChange> = database.withTransaction {
        val waiting = changes.mapTo(HashSet()) { it.id }
        listOf(STATION_KIND, TRACK_KIND).flatMap { kind ->
            val (still, over) = syncDao.getRefused(kind).partition { it.id in waiting }
            over.map { it.id }.chunked(StationSyncRules.MAX_CHANGES).forEach { syncDao.deleteRefused(kind, it) }
            still.map { RefusedChange(it.id, it.op, it.reason, it.dataHash) }
        }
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
        val sent = SyncJson.changesOf(request)
        val since = SyncJson.sinceOf(request)
        val merge = StationSyncRules.merge(
            library(), copy(), sent, response, since, openConflicts(), songs.unsentStations()
        )
        write(merge)
        songs.save(sent, response, since, merge.conflicts.undecided())
        saveRefusals(sent, response)
        syncDao.upsertState(state.copy(since = response.version, pendingRequest = null, lastSyncedAt = now()))
        merge.libraryDeletes
    }

    private suspend fun saveRefusals(sent: List<SyncChange>, response: SyncResponse) {
        // Something was removed, so what was refused for a full account may fit now.
        if (response.removed.isNotEmpty()) syncDao.deleteRefused(STATION_KIND, LIBRARY_FULL)
        if (response.removedTracks.isNotEmpty()) syncDao.deleteRefused(TRACK_KIND, LIBRARY_FULL)
        val songIds = sent.filterIsInstance<TrackChange>().mapTo(HashSet()) { it.id }
        fun kind(id: String) = if (id in songIds) TRACK_KIND else STATION_KIND
        val refusals = StationSyncRules.refusals(sent, response)
        refusals.cleared.groupBy(::kind).forEach { (kind, ids) -> syncDao.deleteRefused(kind, ids) }
        syncDao.upsertRefused(refusals.refused.map { SyncRefusedEntity(kind(it.id), it.id, it.op, it.reason, it.hash) })
    }

    /**
     * The first sync with an account, from its whole library. It joins both sides, deletes nothing here,
     * and leaves stations that differ for the user to choose.
     */
    private suspend fun startWith(accountId: String, account: SyncResponse) = database.withTransaction {
        forget()
        write(StationSyncRules.firstSync(library(), account))
        songs.save(sent = emptyList(), account, since = 0, undecided = emptySet())
        syncDao.upsertState(SyncStateEntity(STATION_KIND, accountId, since = account.version, lastSyncedAt = now()))
    }

    /** Schedules only use library stations, as when the user removes a station by hand. */
    private suspend fun removeSchedules(removed: List<String>) {
        for (stationUuid in removed) {
            scheduleRepository.getSchedulesForStation(stationUuid).forEach { scheduleController.cancel(it.id) }
            scheduleRepository.deleteSchedulesForStation(stationUuid)
        }
    }

    /** Leaves nothing of sync behind. The stations and songs stay. */
    private suspend fun forget() {
        for (kind in listOf(STATION_KIND, TRACK_KIND)) {
            syncDao.clearCopy(kind)
            syncDao.clearRefused(kind)
        }
        syncDao.clearConflicts()
        syncDao.clearState(STATION_KIND)
        database.starredTrackDao.clearSyncIds()
    }

    private suspend fun write(merge: StationSyncRules.Merge) {
        for (item in merge.libraryWrites) {
            if (stationDao.getStationById(item.id) != null) stationDao.updateSynced(item.toSyncUpdate())
            else stationDao.insertStation(item.toNewEntity())
        }
        merge.libraryDeletes.forEach { stationDao.deleteStationById(it) }
        if (merge.replaceCopy) syncDao.clearCopy(STATION_KIND)
        syncDao.upsertCopy(merge.copy.map { (id, item) -> copyEntity(id, item) })
        saveConflicts(merge.conflicts)
    }

    /** Writes nothing if nothing changed, so whoever watches the conflicts isn't woken up. */
    private suspend fun saveConflicts(conflicts: Map<String, OpenConflict>) {
        if (conflicts == openConflicts()) return
        syncDao.clearConflicts()
        syncDao.upsertConflicts(conflicts.map { (id, conflict) -> conflictEntity(id, conflict) })
    }

    private suspend fun openConflicts(): Map<String, OpenConflict> = syncDao.getConflicts().toOpenConflicts()

    private fun List<SyncConflictEntity>.toOpenConflicts(): Map<String, OpenConflict> =
        mapNotNull { entity -> entity.toOpenConflict()?.let { entity.id to it } }.toMap()

    /** Stations that another device removed and the user has to keep or remove. */
    private fun Map<String, OpenConflict>.undecided(): Set<String> = filterValues { it is OpenConflict.Removed }.keys

    private suspend fun library(): List<SyncItem> = stationDao.getAllFavoriteEntities().map { it.toSyncItem() }

    private suspend fun copy(): Map<String, SyncItem?> =
        syncDao.getCopy(STATION_KIND).associate { it.id to it.toSyncItem() }

    private companion object {
        val JSON = "application/json".toMediaType()
        val LIBRARY_FULL = StationSyncRules.LIBRARY_FULL

        /** Enough for 2,000 stations and 15,000 songs in batches of 500, with room to spare. */
        const val MAX_ROUNDS = 50

        /** The server's limit starts again every minute. */
        val SHORT_WAIT = 1.minutes
        const val MAX_WAITS = 5
    }
}
