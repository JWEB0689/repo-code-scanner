package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.data.model.ChatMessageRecord
import com.example.data.model.CodeReviewRecord
import com.example.data.model.TrackedRepo
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    fun observeReviews(userId: String): Flow<List<CodeReviewRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/reviews"
        emitAll(
            db.collection("users").document(uid).collection("reviews")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CodeReviewRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTrackedRepos(userId: String): Flow<List<TrackedRepo>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/tracked_repos"
        emitAll(
            db.collection("users").document(uid).collection("tracked_repos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TrackedRepo::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeChatMessages(userId: String): Flow<List<ChatMessageRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "users/$uid/chat_messages"
        emitAll(
            db.collection("users").document(uid).collection("chat_messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessageRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveReview(record: CodeReviewRecord): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reviews"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("reviews").document()
            docPath = docRef.path
            docRef.set(record.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleBookmark(reviewId: String, bookmarked: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reviews/$reviewId"
        return try {
            val uid = requireUserId()
            require(reviewId.isNotBlank()) { "Review ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("reviews").document(reviewId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "bookmarked" to bookmarked,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateNotes(reviewId: String, notes: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reviews/$reviewId"
        return try {
            val uid = requireUserId()
            require(reviewId.isNotBlank()) { "Review ID must not be blank." }
            val safeNotes = notes.trim().take(2000)
            val docRef = db.collection("users").document(uid).collection("reviews").document(reviewId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "notes" to safeNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun attachGroundingSummary(reviewId: String, groundingSummary: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reviews/$reviewId"
        return try {
            val uid = requireUserId()
            require(reviewId.isNotBlank()) { "Review ID must not be blank." }
            val safeSummary = groundingSummary.trim().take(4000)
            val docRef = db.collection("users").document(uid).collection("reviews").document(reviewId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "groundingSummary" to safeSummary,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReview(reviewId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reviews/$reviewId"
        return try {
            val uid = requireUserId()
            require(reviewId.isNotBlank()) { "Review ID must not be blank." }
            val docRef = db.collection("users").document(uid).collection("reviews").document(reviewId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveTrackedRepo(repo: TrackedRepo): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tracked_repos"
        return try {
            val uid = requireUserId()
            val safeDocId = "${repo.owner}_${repo.name}"
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)
                .ifBlank { "repo_${System.currentTimeMillis()}" }
            val docRef = db.collection("users").document(uid)
                .collection("tracked_repos").document(safeDocId)
            docPath = docRef.path
            docRef.set(repo.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTrackedRepo(repoId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tracked_repos/$repoId"
        return try {
            val uid = requireUserId()
            require(repoId.isNotBlank()) { "Repo ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("tracked_repos").document(repoId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveChatMessage(role: String, text: String, contextTitle: String = ""): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chat_messages"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("chat_messages").document()
            docPath = docRef.path
            val record = ChatMessageRecord(
                userId = uid,
                role = role,
                text = text,
                contextTitle = contextTitle
            )
            docRef.set(record.toCreateMap(uid)).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(messageIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val basePath = "users/$uid/chat_messages"
        return try {
            val col = db.collection("users").document(uid).collection("chat_messages")
            messageIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.filter { it.isNotBlank() }.forEach { id ->
                    batch.delete(col.document(id))
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, basePath)
            Result.failure(e)
        }
    }
}
