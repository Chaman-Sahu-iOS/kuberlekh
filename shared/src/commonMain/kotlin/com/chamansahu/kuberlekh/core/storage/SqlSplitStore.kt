package com.chamansahu.kuberlekh.core.storage

import app.cash.sqldelight.db.SqlDriver
import com.chamansahu.kuberlekh.core.db.KuberLekhDb
import com.chamansahu.kuberlekh.core.db.Split_due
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
        queries.selectAllPeople().executeAsList().forEach { people[it.id] = Person(it.id, it.name, it.created_at) }
        queries.selectAllDues().executeAsList().forEach { r -> toModel(r)?.let { dues[it.id] = it } }
        queries.selectAllDismissed().executeAsList().forEach { dismissed += it }
    }

    override fun people(): List<Person> = people.values.toList()

    override fun putPerson(p: Person) {
        queries.upsertPerson(p.id, p.name, p.createdAtMillis)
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
            people.forEach { queries.upsertPerson(it.id, it.name, it.createdAtMillis) }
            dues.forEach { queries.upsertDue(toRow(it)) }
            dismissed.forEach { queries.insertDismissed(it) }
        }
        this.people.clear(); this.dues.clear(); this.dismissed.clear()
        people.forEach { this.people[it.id] = it }
        dues.forEach { this.dues[it.id] = it }
        this.dismissed += dismissed
    }

    private fun toRow(d: Due) = Split_due(
        id = d.id, person_id = d.personId, amount_paise = d.amount.paise, kind = d.kind.name,
        txn_id = d.txnId, note = d.note, at_millis = d.atMillis, removed_at = d.removedAtMillis,
    )

    private fun toModel(r: Split_due): Due? = runCatching {
        Due(
            id = r.id, personId = r.person_id, amount = Money(r.amount_paise), kind = DueKind.valueOf(r.kind),
            txnId = r.txn_id, note = r.note, atMillis = r.at_millis, removedAtMillis = r.removed_at,
        )
    }.getOrNull()
}
