package com.example.data.remote

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ConversationEntity
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class CloudConversationDoc(
    val userId: String = "",
    val title: String = "",
    val preview: String = "",
    val pinned: Boolean = false,
    val messageCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudMessageDoc(
    val userId: String = "",
    val role: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class RestoredConversation(
    val localIdHint: Long?,
    val title: String,
    val preview: String,
    val pinned: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val messages: List<RestoredMessage>
)

data class RestoredMessage(
    val role: String,
    val text: String,
    val createdAtMillis: Long
)

class CloudSyncRepository(context: Context) {

    private val db: FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private fun requireUserId(): String =
        FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("User must be signed in for cloud sync.")

    private fun convDocId(localId: Long): String = "conv_$localId"
    private fun msgDocId(localId: Long): String = "msg_$localId"

    suspend fun upsertUserProfile(user: FirebaseUser): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val uid = user.uid
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()

            val safeDisplayName = user.displayName
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.take(120)
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }?.take(120)
                ?: "PR Smartbot User"
            val safeEmail = (user.email ?: "").trim().take(254)
            val safePhotoUrl = user.photoUrl?.toString()?.trim()?.takeIf {
                it.startsWith("https://") && it.length <= 2048
            }

            if (!snapshot.exists()) {
                val createMap = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeDisplayName,
                    "email" to safeEmail,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl != null) {
                    createMap["photoUrl"] = safePhotoUrl
                }
                docRef.set(createMap).await()
            } else {
                val updateMap = mutableMapOf<String, Any>(
                    "displayName" to safeDisplayName,
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhotoUrl != null) {
                    updateMap["photoUrl"] = safePhotoUrl
                }
                docRef.update(updateMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncConversation(
        conversation: ConversationEntity,
        messages: List<ChatMessageEntity>
    ): Result<Unit> {
        var path = "users/unknown/conversations"
        return try {
            val uid = requireUserId()
            val cId = convDocId(conversation.id)
            path = "users/$uid/conversations/$cId"
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(cId)

            val safeTitle = conversation.title.trim().ifEmpty { "Chat" }.take(120)
            val safePreview = conversation.preview.trim().take(300)
            val safeCount = messages.size.coerceIn(0, 10000)

            val existingConv = convRef.get().await()
            if (!existingConv.exists()) {
                val createMap = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "preview" to safePreview,
                    "pinned" to conversation.isPinned,
                    "messageCount" to safeCount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                convRef.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "title" to safeTitle,
                    "preview" to safePreview,
                    "pinned" to conversation.isPinned,
                    "messageCount" to safeCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                convRef.update(updateMap).await()
            }

            // Messages are immutable in firestore.rules, so only create missing docs.
            val msgsCol = convRef.collection("messages")
            for (msg in messages) {
                val role = if (msg.role == ChatMessageEntity.ROLE_ASSISTANT) {
                    ChatMessageEntity.ROLE_ASSISTANT
                } else {
                    ChatMessageEntity.ROLE_USER
                }
                val safeText = msg.text.trim().take(20000)
                if (safeText.isEmpty()) continue

                val mId = msgDocId(msg.id)
                val msgRef = msgsCol.document(mId)
                val msgSnap = msgRef.get().await()
                if (!msgSnap.exists()) {
                    val msgMap = mapOf(
                        "userId" to uid,
                        "role" to role,
                        "text" to safeText,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                    msgRef.set(msgMap).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncConversationPin(localId: Long, pinned: Boolean): Result<Unit> {
        var path = "users/unknown/conversations"
        return try {
            val uid = requireUserId()
            val cId = convDocId(localId)
            path = "users/$uid/conversations/$cId"
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(cId)
            val snap = convRef.get().await()
            if (snap.exists()) {
                convRef.update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudConversation(localId: Long): Result<Unit> {
        var path = "users/unknown/conversations"
        return try {
            val uid = requireUserId()
            val cId = convDocId(localId)
            path = "users/$uid/conversations/$cId"
            val convRef = db.collection("users").document(uid)
                .collection("conversations").document(cId)

            val msgsSnapshot = convRef.collection("messages").get().await()
            for (doc in msgsSnapshot.documents) {
                doc.reference.delete().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllCloudConversations(): Result<Unit> {
        var path = "users/unknown/conversations"
        return try {
            val uid = requireUserId()
            path = "users/$uid/conversations"
            val convsSnapshot = db.collection("users").document(uid)
                .collection("conversations").get().await()
            for (convDoc in convsSnapshot.documents) {
                val msgsSnapshot = convDoc.reference.collection("messages").get().await()
                for (msgDoc in msgsSnapshot.documents) {
                    msgDoc.reference.delete().await()
                }
                convDoc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudConversations(): Result<List<RestoredConversation>> {
        var path = "users/unknown/conversations"
        return try {
            val uid = requireUserId()
            path = "users/$uid/conversations"
            val convsSnapshot = db.collection("users").document(uid)
                .collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .get()
                .await()

            val restored = convsSnapshot.documents.map { doc ->
                val createdMs = doc.getTimestamp(
                    "createdAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDate()?.time ?: System.currentTimeMillis()
                val updatedMs = doc.getTimestamp(
                    "updatedAt",
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toDate()?.time ?: createdMs

                val msgsSnapshot = doc.reference.collection("messages")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get()
                    .await()

                val messages = msgsSnapshot.documents.mapNotNull { msgDoc ->
                    val rawRole = msgDoc.getString("role") ?: return@mapNotNull null
                    val role = if (rawRole == ChatMessageEntity.ROLE_ASSISTANT) {
                        ChatMessageEntity.ROLE_ASSISTANT
                    } else {
                        ChatMessageEntity.ROLE_USER
                    }
                    val text = msgDoc.getString("text")?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val msgCreatedMs = msgDoc.getTimestamp(
                        "createdAt",
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )?.toDate()?.time ?: createdMs
                    RestoredMessage(role = role, text = text, createdAtMillis = msgCreatedMs)
                }

                val localIdHint = doc.id.removePrefix("conv_").toLongOrNull()
                RestoredConversation(
                    localIdHint = localIdHint,
                    title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: "Chat",
                    preview = doc.getString("preview").orEmpty(),
                    pinned = doc.getBoolean("pinned") ?: false,
                    createdAtMillis = createdMs,
                    updatedAtMillis = updatedMs,
                    messages = messages
                )
            }
            Result.success(restored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}
