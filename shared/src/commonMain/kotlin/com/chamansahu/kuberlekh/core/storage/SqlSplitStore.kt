package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.db.Split_due
import com.chamansahu.kuberlekh.core.db.Split_person
import com.chamansahu.kuberlekh.core.model.Money
import com.chamansahu.kuberlekh.core.split.Due
import com.chamansahu.kuberlekh.core.split.DueKind
import com.chamansahu.kuberlekh.core.split.Person
import com.chamansahu.kuberlekh.core.split.SplitStore

/** People and the split hisaab in the app database (encrypted); cached in memory, written through. */
class SqlSplitStore(driver: SqlDriver) : SplitStore {
    private val queries = KuberLekhDb(driver).splitQueries
    private val people = LinkedHashMap<String, Person>()
    private val dues = LinkedHashMap<String, Due>()
    private val dismissed = LinkedHashSet<String>()

    init {
        queries.selectAllPeople().executeAsList().forEach { people[it.id] = toModel(it) }
        queries.selectAllDues().executeAsList().forEach { r -> toModel(r)?.let { dues[it.id] = it } }
        queries.selectAllDismissed().executeAsList().forEach { dismissed += it }
    }

    override fun people(): List<Person> = people.values.toList()

    override fun putPerson(p: Person) {
        queries.upsertPerson(toRow(p))
        people[p.id] = p
    }

    override fun deletePerson(id: String) {
        queries.deletePerson(id)
        people.remove(id)
    }

    override fun dues(): List<Due> = dues.values.toList()

    override fun putDue(d: Due) {
        queries.upsertDue(toRow(d))
        dues[d.id] = d
    }

    override fun dismissed(): Set<String> = dismissed.toSet()

    override fun dismiss(txnId: String) {
        queries.insertDismissed(txnId)
        dismissed += txnId
    }

    private var device: String? = null

    override fun deviceId(): String = device
        ?: queries.selectMeta(DEVICE_KEY).executeAsOneOrNull()?.also { device = it }
        ?: kotlin.uuid.Uuid.random().toString().also { setDeviceId(it) }

    override fun setDeviceId(id: String) {
        queries.upsertMeta(DEVICE_KEY, id)
        device = id
    }

    override fun clear() {
        queries.transaction {
            queries.deleteAllDues()
            queries.deleteAllPeople()
            queries.deleteAllDismissed()
        }
        people.clear(); dues.clear(); dismissed.clear()
    }

    /** Restore: all or nothing, in one database transaction. */
    override fun replaceAll(people: List<Person>, dues: List<Due>, dismissed: Collection<String>) {
        queries.transaction {
            queries.deleteAllDues()
            queries.deleteAllPeople()
            queries.deleteAllDismissed()
            people.forEach { queries.upsertPerson(toRow(it)) }
            dues.forEach { queries.upsertDue(toRow(it)) }
            dismissed.forEach { queries.insertDismissed(it) }
        }
        this.people.clear(); this.dues.clear(); this.dismissed.clear()
        people.forEach { this.people[it.id] = it }
        dues.forEach { this.dues[it.id] = it }
        this.dismissed += dismissed
    }

    private fun toRow(p: Person) = Split_person(
        id = p.id, name = p.name, created_at = p.createdAtMillis,
        pair_key = p.pairKey, peer_device = p.peerDevice, synced_at = p.syncedAtMillis,
    )

    private fun toModel(r: Split_person) = Person(
        id = r.id, name = r.name, createdAtMillis = r.created_at,
        pairKey = r.pair_key, peerDevice = r.peer_device, syncedAtMillis = r.synced_at,
    )

    private fun toRow(d: Due) = Split_due(
        id = d.id, person_id = d.personId, amount_paise = d.amount.paise, kind = d.kind.name,
        txn_id = d.txnId, note = d.note, at_millis = d.atMillis, removed_at = d.removedAtMillis,
        origin = d.origin, twin_of = d.twinOf,
    )

    private fun toModel(r: Split_due): Due? = runCatching {
        Due(
            id = r.id, personId = r.person_id, amount = Money(r.amount_paise), kind = DueKind.valueOf(r.kind),
            txnId = r.txn_id, note = r.note, atMillis = r.at_millis, removedAtMillis = r.removed_at,
            origin = r.origin, twinOf = r.twin_of,
        )
    }.getOrNull()

    private companion object {
        const val DEVICE_KEY = "device"
    }
}
