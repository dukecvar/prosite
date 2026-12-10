package dev.dukecvar.prosite.db

import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant

data class MessageRow(
    val id: Int,
    val fromName: String,
    val fromEmail: String,
    val subject: String,
    val body: String,
    val read: Boolean,
    val createdAt: Instant,
)

interface MessageStore {
    fun add(fromName: String, fromEmail: String, subject: String, body: String, now: Instant): MessageRow

    /** Newest first. */
    fun list(): List<MessageRow>
    fun get(id: Int): MessageRow?
    fun setRead(id: Int, read: Boolean): MessageRow?
    fun delete(id: Int): Boolean
    fun unreadCount(): Int
}

class ExposedMessageStore(private val db: Database) : MessageStore {
    private fun ResultRow.toMessage() = MessageRow(
        id = this[MessagesTable.id],
        fromName = this[MessagesTable.fromName],
        fromEmail = this[MessagesTable.fromEmail],
        subject = this[MessagesTable.subject],
        body = this[MessagesTable.body],
        read = this[MessagesTable.read],
        createdAt = this[MessagesTable.createdAt],
    )

    override fun add(fromName: String, fromEmail: String, subject: String, body: String, now: Instant): MessageRow =
        transaction(db) {
            MessagesTable.insert {
                it[MessagesTable.fromName] = fromName
                it[MessagesTable.fromEmail] = fromEmail
                it[MessagesTable.subject] = subject
                it[MessagesTable.body] = body
                it[read] = false
                it[createdAt] = now
            }.resultedValues!!.single().toMessage()
        }

    override fun list(): List<MessageRow> = transaction(db) {
        MessagesTable.selectAll()
            .orderBy(MessagesTable.createdAt to SortOrder.DESC, MessagesTable.id to SortOrder.DESC)
            .map { it.toMessage() }
    }

    override fun get(id: Int): MessageRow? = transaction(db) {
        MessagesTable.selectAll().where { MessagesTable.id eq id }.singleOrNull()?.toMessage()
    }

    override fun setRead(id: Int, read: Boolean): MessageRow? = transaction(db) {
        val n = MessagesTable.update({ MessagesTable.id eq id }) { it[MessagesTable.read] = read }
        if (n == 0) null else get(id)
    }

    override fun delete(id: Int): Boolean = transaction(db) {
        MessagesTable.deleteWhere { MessagesTable.id eq id } > 0
    }

    override fun unreadCount(): Int = transaction(db) {
        MessagesTable.selectAll().where { MessagesTable.read eq false }.count().toInt()
    }
}
