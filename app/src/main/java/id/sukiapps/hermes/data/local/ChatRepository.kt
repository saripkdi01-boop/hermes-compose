package id.sukiapps.hermes.data.local

import id.sukiapps.hermes.data.agent.ActivityLogger
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository data lokal: conversations + messages via Room.
 * Judul otomatis = pesan user pertama (maks 40 karakter), seperti legacy.
 */
@Singleton
class ChatRepository @Inject constructor(
    private val dao: HermesDao,
    private val prefs: AppPrefs,
    // v10: jejak aktivitas (tab ① Layar Agen) untuk pesan user.
    private val activity: ActivityLogger
) {
    fun conversations(): Flow<List<ConversationEntity>> = dao.allConversations()

    fun searchConversations(q: String): Flow<List<ConversationEntity>> =
        if (q.isBlank()) dao.allConversations() else dao.searchConversations(q)

    fun messages(convId: Long): Flow<List<MessageEntity>> = dao.messagesByConv(convId)

    suspend fun conversation(id: Long): ConversationEntity? = dao.conversationById(id)

    suspend fun lastMessages(convId: Long, n: Int): List<MessageEntity> =
        dao.lastMessages(convId, n).reversed()

    /** Buat percakapan baru; kembalikan id. */
    suspend fun newConversation(title: String, persona: String?): Long {
        val now = System.currentTimeMillis()
        return dao.insertConversation(
            ConversationEntity(
                title = title.ifBlank { "Percakapan baru" },
                createdAt = now,
                updatedAt = now,
                persona = persona?.ifBlank { null }
            )
        )
    }

    suspend fun addMessage(
        convId: Long,
        role: String,
        content: String,
        attachmentPath: String? = null,
        // v10: konteks balasan (reply quote). Default null → semua
        // pemanggil lama tetap kompilasi tanpa perubahan.
        replyToId: Long? = null,
        replyToExcerpt: String? = null,
        forwardedFrom: String? = null
    ): Long {
        val id = dao.insertMessage(
            MessageEntity(
                convId = convId,
                role = role,
                content = content,
                createdAt = System.currentTimeMillis(),
                attachmentPath = attachmentPath,
                replyToId = replyToId,
                replyToExcerpt = replyToExcerpt,
                forwardedFrom = forwardedFrom
            )
        )
        dao.touchConversation(convId, System.currentTimeMillis())
        // v10: catat pesan user ke aktivitas (best-effort).
        if (role == "user") {
            try {
                activity.log(
                    title = if (replyToId != null) "Membalas pesan" else "Pesan dikirim",
                    snippet = content.take(80),
                    icon = "chat",
                    refId = convId
                )
            } catch (e: Exception) {
                // Jangan gagalkan pengiriman pesan.
            }
        }
        return id
    }

    /** v10: satu pesan by id (kutipan reply). */
    suspend fun messageById(id: Long): MessageEntity? = dao.messageById(id)

    /** v10: seluruh pesan satu thread ASC (untuk konteks ±4 sekitar kutipan). */
    suspend fun messagesByConvOnce(convId: Long): List<MessageEntity> =
        dao.messagesByConvOnce(convId)

    /** v11: daftar percakapan sekali baca (untuk worker brief mingguan/harian). */
    suspend fun allConversationsOnce(): List<ConversationEntity> =
        dao.allConversationsOnce()

    /** v11: segarkan updated_at percakapan (untuk worker brief). */
    suspend fun touch(id: Long) =
        dao.touchConversation(id, System.currentTimeMillis())

    /** v10: hapus satu pesan (menu "Hapus" di bubble). */
    suspend fun deleteMessage(id: Long) = dao.deleteMessageById(id)

    suspend fun setReaction(id: Long, reaction: String?) =
        dao.updateReaction(id, reaction)

    /** v8: teruskan pesan ke percakapan tujuan sebagai pesan user. */
    suspend fun forwardMessage(
        targetConvId: Long, content: String, forwardedFrom: String
    ): Long = addMessage(
        targetConvId, "user", content,
        forwardedFrom = forwardedFrom
    )

    suspend fun updateMessageContent(id: Long, content: String) =
        dao.updateMessageContent(id, content)

    suspend fun rename(id: Long, title: String) =
        dao.renameConversation(id, title, System.currentTimeMillis())

    /** Edit pesan user: hapus semua pesan setelahnya, update isinya. */
    suspend fun editUserMessage(convId: Long, msgId: Long, newText: String) {
        dao.deleteMessagesAfter(convId, msgId)
        dao.updateMessageContent(msgId, newText)
        dao.touchConversation(convId, System.currentTimeMillis())
    }

    suspend fun setPinned(id: Long, pinned: Boolean) = dao.setPinned(id, pinned)

    suspend fun setArchived(id: Long, archived: Boolean) = dao.setArchived(id, archived)

    /** Hapus percakapan + seluruh pesannya. */
    suspend fun deleteConversation(id: Long) {
        dao.deleteMessagesByConv(id)
        dao.conversationById(id)?.let { dao.deleteConversation(it) }
        if (prefs.currentConvId == id) prefs.currentConvId = -1L
    }

    /** Judul dari pesan user pertama (maks 40 char). */
    fun makeTitle(firstUserText: String): String {
        val t = firstUserText.trim().replace(Regex("\\s+"), " ")
        return if (t.length <= 40) t else t.substring(0, 40) + "…"
    }
}
