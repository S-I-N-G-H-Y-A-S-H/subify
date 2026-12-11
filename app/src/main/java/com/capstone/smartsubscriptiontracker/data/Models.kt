package com.capstone.smartsubscriptiontracker.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties

enum class BillingCycle { MONTHLY, QUARTERLY, YEARLY, CUSTOM }
enum class IntervalUnit { DAY, WEEK, MONTH, YEAR }
enum class SubscriptionStatus { ACTIVE, INACTIVE }

data class Subscription(
    @get:Exclude val id: String = "",
    val serviceId: String? = null,
    val serviceName: String = "",
    val category: String = "",
    val price: Double = 0.0,
    val currency: String = "INR",
    val billingCycle: BillingCycle = BillingCycle.MONTHLY,
    val customInterval: Int? = null,
    val customUnit: IntervalUnit? = null,
    val startDate: Timestamp = Timestamp.now(),
    val nextRenewalDate: Timestamp = Timestamp.now(),
    val status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
    val hidden: Boolean = false,
    val archivedAt: Timestamp? = null,
    val createdAt: Timestamp = Timestamp.now(),
    val updatedAt: Timestamp = Timestamp.now()
)

data class UserProfile(
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val phone: String = "",
    val photoData: String? = null,
    val interests: List<String> = emptyList(),
    val interestPromptStatus: String = "pending",
    val remindersEnabled: Boolean = true,
    val reminderDays: List<Int> = listOf(7, 3, 1, 0),
    val createdAt: Timestamp = Timestamp.now()

)

/** True when the user cancelled this subscription but kept it for their history. */
val Subscription.isArchived: Boolean get() = archivedAt != null