package com.example.meditakip.profile

import com.example.meditakip.model.AgeUtils
import com.example.meditakip.model.Profile
import com.example.meditakip.model.ProfileMode
import com.example.meditakip.model.Relation
import com.example.meditakip.util.resultOf
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class ProfileRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val col get() = db.collection("profiles")

    fun observeProfiles(ownerUid: String): Flow<List<Profile>> = callbackFlow {
        val registration = col.whereEqualTo("ownerUid", ownerUid)
            .addSnapshotListener { snap, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val list = snap?.documents.orEmpty()
                    .map { it.toProfile() }
                    .sortedWith(
                        compareByDescending<Profile> { it.yakinlik == Relation.SELF }
                            .thenBy { it.ad.lowercase() }
                    )
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    suspend fun ensureSelfProfile(
        ownerUid: String,
        ad: String,
        dogumTarihi: String
    ): Result<Profile> = resultOf {
        val ref = col.document(selfId(ownerUid))
        val snap = ref.get().await()
        if (snap.exists()) {
            val existing = snap.toProfile()
            if (existing.personUid.isBlank()) {
                ref.update("personUid", ownerUid).await()
                existing.copy(personUid = ownerUid)
            } else {
                existing
            }
        } else {
            val profile = Profile(
                id = ref.id,
                ownerUid = ownerUid,
                personUid = ownerUid,
                ad = ad.trim(),
                dogumTarihi = dogumTarihi,
                yakinlik = Relation.SELF,
                mod = AgeUtils.suggestedMode(dogumTarihi)
            )
            ref.set(profile.toMap()).await()
            profile
        }
    }

    suspend fun findRegisteredSelfProfile(
        ad: String,
        dogumTarihiIso: String? = null
    ): Result<Profile?> = resultOf {
        val cleanName = ad.trim()
        val snap = col.whereEqualTo("yakinlik", Relation.SELF.value).get().await()
        snap.documents
            .map { it.toProfile() }
            .firstOrNull { candidate ->
                val nameMatches = candidate.ad.equals(cleanName, ignoreCase = true)
                val dateMatches = dogumTarihiIso.isNullOrBlank() ||
                        candidate.dogumTarihi == dogumTarihiIso
                nameMatches && dateMatches
            }
    }

    suspend fun create(
        ownerUid: String,
        personUid: String,
        ad: String,
        dogumTarihi: String,
        yakinlik: Relation,
        mod: ProfileMode = AgeUtils.suggestedMode(dogumTarihi)
    ): Result<Profile> = resultOf {
        val ref = col.document()
        val profile = Profile(ref.id, ownerUid, personUid, ad.trim(), dogumTarihi, yakinlik, mod)
        ref.set(profile.toMap()).await()
        profile
    }

    suspend fun update(profile: Profile): Result<Unit> = resultOf {
        col.document(profile.id).update(
            mapOf(
                "ad" to profile.ad.trim(),
                "dogumTarihi" to profile.dogumTarihi,
                "mod" to profile.mod.value
            )
        ).await()
    }

    suspend fun delete(profile: Profile): Result<Unit> = resultOf {
        require(profile.yakinlik != Relation.SELF) { "Kendim profili silinemez." }
        col.document(profile.id).delete().await()
    }

    private fun selfId(ownerUid: String) = "${ownerUid}_self"

    private fun Profile.toMap() = hashMapOf<String, Any>(
        "ownerUid" to ownerUid,
        "personUid" to personUid,
        "ad" to ad,
        "dogumTarihi" to dogumTarihi,
        "yakinlik" to yakinlik.value,
        "mod" to mod.value,
        "olusturmaTarihi" to FieldValue.serverTimestamp()
    )

    private fun DocumentSnapshot.toProfile(): Profile {
        val owner = getString("ownerUid").orEmpty()
        val person = getString("personUid").orEmpty().ifBlank { owner }
        return Profile(
            id = id,
            ownerUid = owner,
            personUid = person,
            ad = getString("ad").orEmpty(),
            dogumTarihi = getString("dogumTarihi").orEmpty(),
            yakinlik = Relation.fromValue(getString("yakinlik")),
            mod = ProfileMode.fromValue(getString("mod"))
        )
    }
}