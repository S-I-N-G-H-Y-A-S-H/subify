package com.capstone.smartsubscriptiontracker

import com.capstone.smartsubscriptiontracker.data.SubscriptionRepository
import com.capstone.smartsubscriptiontracker.data.UserRepository
import com.google.firebase.auth.FirebaseUser
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

object DataExport {

    // Returns the user's profile and every subscription as readable JSON text.
    suspend fun build(
        user: FirebaseUser,
        users: UserRepository,
        subscriptions: SubscriptionRepository
    ): String {
        val profile = users.fetchProfile(user.uid)
        val list = subscriptions.fetchAllOnce()

        val account = JSONObject()
            .put("name", profile?.displayName?.takeIf { it.isNotBlank() } ?: user.displayName ?: "")
            .put("email", profile?.email?.takeIf { it.isNotBlank() } ?: user.email ?: "")
            .put("phone", profile?.phone ?: "")
            .put("memberSince", profile?.createdAt?.toDate()?.toInstant()?.toString() ?: JSONObject.NULL)
            .put("interests", JSONArray(profile?.interests ?: emptyList<String>()))
            .put("remindersEnabled", profile?.remindersEnabled ?: true)
            .put("reminderDays", JSONArray(profile?.reminderDays ?: emptyList<Int>()))

        val subs = JSONArray()
        list.sortedBy { it.serviceName.lowercase() }.forEach { s ->
            subs.put(
                JSONObject()
                    .put("serviceName", s.serviceName)
                    .put("category", s.category)
                    .put("price", s.price)
                    .put("currency", s.currency)
                    .put("billingCycle", s.billingCycle.name)
                    .put("customInterval", s.customInterval ?: JSONObject.NULL)
                    .put("customUnit", s.customUnit?.name ?: JSONObject.NULL)
                    .put("startDate", s.startDate.toDate().toInstant().toString())
                    .put("nextRenewalDate", s.nextRenewalDate.toDate().toInstant().toString())
                    .put("status", s.status.name)
                    .put("hidden", s.hidden)
                    .put("createdAt", s.createdAt.toDate().toInstant().toString())
                    .put("updatedAt", s.updatedAt.toDate().toInstant().toString())
            )
        }

        return JSONObject()
            .put("app", "Subify")
            .put("exportedAt", Instant.now().toString())
            .put("account", account)
            .put("subscriptions", subs)
            .toString(2)
    }
}