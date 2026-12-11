package com.capstone.smartsubscriptiontracker.data

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FieldValue

class SubscriptionRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    private fun collection(): CollectionReference {
        val uid = auth.currentUser?.uid ?: error("Not signed in")
        return db.collection("users").document(uid).collection("subscriptions")
    }

    // Live list: emits again whenever anything changes, including offline edits.
    fun observeAll(): Flow<List<Subscription>> = callbackFlow {
        val registration = collection().addSnapshotListener { snap, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            val list = snap?.documents?.mapNotNull { d ->
                d.toObject(Subscription::class.java)?.copy(id = d.id)
            }.orEmpty()
            trySend(list)
        }
        awaitClose { registration.remove() }
    }

    // Add (empty id) or overwrite (existing id).
    fun save(sub: Subscription): Task<Void> {
        val ref = if (sub.id.isEmpty()) collection().document() else collection().document(sub.id)
        val now = Timestamp.now()
        val createdAt = if (sub.id.isEmpty()) now else sub.createdAt
        return ref.set(sub.copy(createdAt = createdAt, updatedAt = now))
    }

    fun delete(id: String): Task<Void> = collection().document(id).delete()

    // Deletes several subscriptions in one go (all succeed or none do).
    fun deleteMany(ids: Collection<String>): Task<Void> {
        val col = collection()
        val batch = db.batch()
        ids.forEach { batch.delete(col.document(it)) }
        return batch.commit()
    }

    // One-time read of every subscription (used for the data export).
    suspend fun fetchAllOnce(): List<Subscription> =
        collection().get().await().documents.mapNotNull { d ->
            d.toObject(Subscription::class.java)?.copy(id = d.id)
        }


    fun setStatus(id: String, status: SubscriptionStatus): Task<Void> =
        collection().document(id).update(
            mapOf("status" to status.name, "updatedAt" to Timestamp.now())
        )

    fun setHidden(id: String, hidden: Boolean): Task<Void> =
        collection().document(id).update(
            mapOf("hidden" to hidden, "updatedAt" to Timestamp.now())
        )
    // Archive keeps the document (and therefore its spending history).
    fun archive(id: String): Task<Void> = archiveMany(listOf(id))

    fun archiveMany(ids: Collection<String>): Task<Void> {
        require(ids.isNotEmpty()) { "Nothing to archive" }
        val col = collection()
        val batch = db.batch()
        val now = Timestamp.now()
        ids.forEach { id ->
            batch.update(
                col.document(id),
                mapOf("archivedAt" to now, "updatedAt" to now)
            )
        }
        return batch.commit()
    }

    // Restore clears the flag and rolls the renewal forward, so reminders
    // don't fire for a date that passed while it was archived.
    fun restore(id: String, nextRenewal: Timestamp): Task<Void> =
        collection().document(id).update(
            mapOf(
                "archivedAt" to FieldValue.delete(),
                "nextRenewalDate" to nextRenewal,
                "updatedAt" to Timestamp.now()
            )
        )
}

class UserRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private fun doc(uid: String): DocumentReference = db.collection("users").document(uid)

    // Call once after sign-in. Creates the profile only if it doesn't exist yet.
    suspend fun ensureProfile(user: FirebaseUser) {
        val ref = doc(user.uid)
        val snap = ref.get().await()
        if (!snap.exists()) {
            ref.set(
                UserProfile(
                    displayName = user.displayName.orEmpty(),
                    email = user.email.orEmpty(),
                    photoUrl = user.photoUrl?.toString()
                )
            )
        }
    }

    // status: "completed" (picked interests) or "skipped". Uses merge so it also
    // works if the profile document is not there yet.
    fun saveInterests(uid: String, interests: List<String>, status: String): Task<Void> =
        doc(uid).set(
            mapOf("interests" to interests, "interestPromptStatus" to status),
            SetOptions.merge()
        )

    // Live copy of the user's profile document (null if it doesn't exist yet).
    fun observeProfile(uid: String): Flow<UserProfile?> = callbackFlow {
        val registration = doc(uid).addSnapshotListener { snap, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            trySend(snap?.toObject(UserProfile::class.java))
        }
        awaitClose { registration.remove() }
    }

    fun updateName(uid: String, name: String): Task<Void> =
        doc(uid).set(mapOf("displayName" to name), SetOptions.merge())

    fun updatePhone(uid: String, phone: String): Task<Void> =
        doc(uid).set(mapOf("phone" to phone), SetOptions.merge())

    // Pass null to remove the photo.
    fun setPhoto(uid: String, photoData: String?): Task<Void> =
        doc(uid).set(mapOf("photoData" to photoData), SetOptions.merge())

    suspend fun fetchProfile(uid: String): UserProfile? =
        doc(uid).get().await().toObject(UserProfile::class.java)

    fun setRemindersEnabled(uid: String, enabled: Boolean): Task<Void> =
        doc(uid).set(mapOf("remindersEnabled" to enabled), SetOptions.merge())

    // Deletes every subscription and the profile document. Needs a connection:
    // it reads from the server first so nothing is half-deleted while offline.
    suspend fun deleteAccountData(uid: String) {
        val subs = doc(uid).collection("subscriptions")
        val snapshot = subs.get(Source.SERVER).await()
        snapshot.documents.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
        doc(uid).delete().await()
    }
}