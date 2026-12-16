package com.example.data.remote

import android.util.Log
import com.example.KatkatApplication
import com.example.data.model.ChatMessage
import com.example.data.model.DatingProfile
import com.example.data.model.KatkatNotification
import com.example.data.model.KatkatNotificationType
import com.example.data.model.SubscriptionState
import com.example.data.model.SubscriptionTier
import com.example.data.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.google.firebase.firestore.Source

class FirestoreManager {

  private val tag = "FirestoreManager"

  private val session = PhoneAuthManager()
  private val firestore: FirebaseFirestore?
    get() = if (session.currentUserId == null) null else client

  private val client: FirebaseFirestore? by lazy {
    try {
      FirebaseFirestore.getInstance()
    } catch (e: Exception) {
      Log.w(tag, "Firestore initialization skipped/unavailable")
      null
    }
  }

  val isAvailable: Boolean
    get() = firestore != null

  // ==========================================
  // User Profile Real-Time Syncing
  // ==========================================

  suspend fun syncUserProfile(profile: UserProfile): Boolean {
    val db = firestore ?: return false
    if (profile.id != PhoneAuthManager().currentUserId) return false
    return try {
      val cloudPhotos = profile.photos.filter { it.isNotBlank() }
      val data = mapOf(
        "id" to profile.id,
        "name" to profile.name,
        "age" to profile.age,
        "gender" to profile.gender,
        "pronouns" to profile.pronouns,
        "bio" to profile.bio,
        "occupation" to profile.occupation,
        "education" to profile.education,
        "hometown" to profile.hometown,
        "height" to profile.height,
        "zodiac" to profile.zodiac,
        "datingIntention" to profile.datingIntention,
        "drinking" to profile.drinking,
        "smoking" to profile.smoking,
        "pets" to profile.pets,
        "passions" to profile.passions,
        "photos" to cloudPhotos,
        "promptQuestion" to profile.promptQuestion,
        "promptAnswer" to profile.promptAnswer,
        "isOnboardingCompleted" to profile.isOnboardingCompleted,
        "phoneNumber" to profile.phoneNumber,
        "countryCode" to profile.countryCode,
        "email" to profile.email,
        "dob" to profile.dob,
        "currentLocationCity" to profile.currentLocationCity,
        "currentLocationCountry" to profile.currentLocationCountry,
        "latitude" to profile.latitude,
        "longitude" to profile.longitude,
        "isPhoneVerified" to profile.isPhoneVerified,
        "isAccountDisabled" to profile.isAccountDisabled,
        "isPaused" to profile.isAccountDisabled,
        "isProfileHidden" to profile.isAccountDisabled,
        "profileCompletionPercent" to profile.calculateProfileStrength(),
        "maxDistanceKm" to profile.maxDistanceKm,
        "minAgePreference" to profile.minAgePreference,
        "maxAgePreference" to profile.maxAgePreference,
        "interestedInGender" to profile.interestedInGender,
        "preferDatingIntention" to profile.preferDatingIntention,
        "preferDrinking" to profile.preferDrinking,
        "preferSmoking" to profile.preferSmoking,
        "preferZodiac" to profile.preferZodiac,
        "updatedAt" to System.currentTimeMillis()
      )
      db.collection("users")
        .document(profile.id)
        .set(data, SetOptions.merge())
        .await()
      true
    } catch (e: Exception) {
      if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        Log.w(tag, "Firestore profile sync notice: Permission denied in Firebase console rules. Using local database.")
      } else {
        Log.w(tag, "Firestore profile sync notice")
      }
      false
    }
  }

  /**
   * Permanently deletes a user's account and all associated data from Cloud Firestore.
   * Cleans up profile from users, discovery_profiles, likes, passes,
   * matches, chats, conversations, notifications, and moves that profile with its full data
   * to the deleted_accounts collection.
   */
  suspend fun deleteUserProfile(userId: String, profile: UserProfile? = null): Boolean {
    val db = firestore ?: return false
    if (userId != PhoneAuthManager().currentUserId) return false
    return try {
      // Fetch user profile from "users" if not passed in
      val existingDoc = try {
        db.collection("users").document(userId).get().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error fetching user document")
        null
      }
      val fetchedProfile = if (existingDoc?.exists() == true) {
        existingDoc.data?.let { parseUserProfileData(userId, it, "+91") }
      } else null
      val targetProfile = profile ?: fetchedProfile

      val cleanDigits = targetProfile?.phoneNumber?.filter { it.isDigit() }.orEmpty()
      val rawPhone = targetProfile?.phoneNumber.orEmpty()
      val countryCode = targetProfile?.countryCode ?: "+91"
      val cleanCountryCode = countryCode.filter { it.isDigit() }
      val fullWithPlus = if (rawPhone.startsWith("+")) rawPhone else "+$cleanCountryCode$cleanDigits"

      // 1. Move that profile to "deleted_accounts" collection with all its profile data
      run {
        val deletedRecord = mutableMapOf<String, Any?>(
          "id" to userId,
          "userId" to userId,
          "phoneNumber" to rawPhone,
          "cleanPhone" to cleanDigits,
          "fullPhoneNumber" to fullWithPlus,
          "countryCode" to countryCode,
          "deletedTimestamp" to System.currentTimeMillis()
        )
        if (targetProfile != null) {
          deletedRecord["name"] = targetProfile.name
          deletedRecord["age"] = targetProfile.age
          deletedRecord["gender"] = targetProfile.gender
          deletedRecord["pronouns"] = targetProfile.pronouns
          deletedRecord["bio"] = targetProfile.bio
          deletedRecord["occupation"] = targetProfile.occupation
          deletedRecord["education"] = targetProfile.education
          deletedRecord["hometown"] = targetProfile.hometown
          deletedRecord["height"] = targetProfile.height
          deletedRecord["zodiac"] = targetProfile.zodiac
          deletedRecord["datingIntention"] = targetProfile.datingIntention
          deletedRecord["drinking"] = targetProfile.drinking
          deletedRecord["smoking"] = targetProfile.smoking
          deletedRecord["pets"] = targetProfile.pets
          deletedRecord["passions"] = targetProfile.passions
          deletedRecord["photos"] = targetProfile.photos
          deletedRecord["promptQuestion"] = targetProfile.promptQuestion
          deletedRecord["promptAnswer"] = targetProfile.promptAnswer
          deletedRecord["email"] = targetProfile.email
          deletedRecord["dob"] = targetProfile.dob
          deletedRecord["currentLocationCity"] = targetProfile.currentLocationCity
          deletedRecord["currentLocationCountry"] = targetProfile.currentLocationCountry
          deletedRecord["latitude"] = targetProfile.latitude
          deletedRecord["longitude"] = targetProfile.longitude
          deletedRecord["isPhoneVerified"] = targetProfile.isPhoneVerified
          deletedRecord["isOnboardingCompleted"] = targetProfile.isOnboardingCompleted
        }

        db.runBatch { batch ->
          batch.set(db.collection("deleted_accounts").document(userId), deletedRecord)
          batch.set(db.collection("deleted_ids").document(userId), mapOf("deleted" to true))
          batch.delete(db.collection("users").document(userId))
          batch.delete(db.collection("discovery_profiles").document(userId))
          batch.delete(db.collection("discovery_index").document(userId))
        }.await()
      }

      // 5. Delete likes sent by user or sent to user
      try {
        val likesFrom = db.collection("likes").whereEqualTo("fromUserId", userId).get().await()
        likesFrom.documents.forEach { it.reference.delete() }
        val likesTo = db.collection("likes").whereEqualTo("toUserId", userId).get().await()
        likesTo.documents.forEach { it.reference.delete() }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting likes")
      }

      // 6. Delete passes sent by user or sent to user
      try {
        val passesFrom = db.collection("passes").whereEqualTo("fromUserId", userId).get().await()
        passesFrom.documents.forEach { it.reference.delete() }
        val passesTo = db.collection("passes").whereEqualTo("toUserId", userId).get().await()
        passesTo.documents.forEach { it.reference.delete() }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting passes")
      }

      // 7. Delete mutual matches involving user
      try {
        val matches1 = db.collection("matches").whereEqualTo("user1Id", userId).get().await()
        matches1.documents.forEach { it.reference.delete() }
        val matches2 = db.collection("matches").whereEqualTo("user2Id", userId).get().await()
        matches2.documents.forEach { it.reference.delete() }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting mutual matches")
      }

      // Block history and safety reports are retained for server-side moderation.
      // 10. Delete chat_messages and messages involving user
      try {
        for (coll in listOf("chat_messages", "messages")) {
          val msgsSender = db.collection(coll).whereEqualTo("senderId", userId).get().await()
          msgsSender.documents.forEach { it.reference.delete() }
          val msgsRecip = db.collection(coll).whereEqualTo("recipientId", userId).get().await()
          msgsRecip.documents.forEach { it.reference.delete() }
          val msgsMatch = db.collection(coll).whereEqualTo("matchId", userId).get().await()
          msgsMatch.documents.forEach { it.reference.delete() }
        }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting chat messages")
      }

      // 11. Delete conversations involving user
      try {
        val conv1 = db.collection("conversations").whereEqualTo("matchId", userId).get().await()
        conv1.documents.forEach { it.reference.delete() }
        val conv2 = db.collection("conversations").whereEqualTo("currentUserId", userId).get().await()
        conv2.documents.forEach { it.reference.delete() }
        val conv3 = db.collection("conversations").whereEqualTo("user1Id", userId).get().await()
        conv3.documents.forEach { it.reference.delete() }
        val conv4 = db.collection("conversations").whereEqualTo("user2Id", userId).get().await()
        conv4.documents.forEach { it.reference.delete() }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting conversations")
      }

      // 12. Delete notifications / app_notifications involving user
      try {
        for (coll in listOf("notifications", "app_notifications")) {
          val notifsUser = db.collection(coll).whereEqualTo("userId", userId).get().await()
          notifsUser.documents.forEach { it.reference.delete() }
          val notifsSender = db.collection(coll).whereEqualTo("senderId", userId).get().await()
          notifsSender.documents.forEach { it.reference.delete() }
        }
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting notifications")
      }

      Log.d(tag, "Successfully wiped active cloud data and moved profile to deleted_accounts")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice deleting user profile")
      false
    }
  }

  /**
   * Checks if a previously deleted profile exists in deleted_accounts for the given phone number.
   */
  suspend fun fetchDeletedAccountByPhone(phoneNumber: String, countryCode: String = "+91"): UserProfile? {
    return fetchOwnProfile("deleted_accounts", countryCode)
  }

  /**
   * Restores a previously deleted user profile into active collections and removes from deleted_accounts.
   */
  suspend fun restoreDeletedAccount(profile: UserProfile): Boolean {
    val db = firestore ?: return false
    return try {
      val completedProfile = profile.copy(isOnboardingCompleted = true, isAccountDisabled = false)
      // 1. Save user back to users collection
      if (!syncUserProfile(completedProfile)) return false

      // 2. Publish back to canonical discovery_profiles
      if (!publishUserToDiscovery(completedProfile)) return false

      // 3. Remove entry from deleted_accounts
      permanentlyDeleteFromDeletedAccounts(
        userId = completedProfile.id,
        phoneNumber = completedProfile.phoneNumber,
        countryCode = completedProfile.countryCode
      )
    } catch (e: Exception) {
      Log.w(tag, "Notice restoring deleted account")
      false
    }
  }

  /**
   * Permanently removes a previously deleted account from deleted_accounts collection.
   * Invoked when user chooses "Create New" upon re-entering with the same mobile number.
   */
  suspend fun permanentlyDeleteFromDeletedAccounts(userId: String, phoneNumber: String, countryCode: String = "+91"): Boolean {
    val db = firestore ?: return false
    if (userId != PhoneAuthManager().currentUserId) return false
    return try {
      db.runBatch { batch ->
        batch.delete(db.collection("deleted_accounts").document(userId))
        batch.delete(db.collection("deleted_ids").document(userId))
      }.await()
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun parseUserProfileData(docId: String, data: Map<String, Any?>, fallbackCountryCode: String): UserProfile {
    @Suppress("UNCHECKED_CAST")
    val restoredId = (data["id"] as? String)?.takeIf { it.isNotBlank() && !it.startsWith("deleted_") }
      ?: ((data["userId"] as? String)?.takeIf { it.isNotBlank() && !it.startsWith("deleted_") }
      ?: docId.removePrefix("deleted_"))
    return UserProfile(
      id = restoredId,
      name = data["name"] as? String ?: "",
      age = (data["age"] as? Number)?.toInt() ?: 0,
      gender = data["gender"] as? String ?: "",
      pronouns = data["pronouns"] as? String ?: "",
      bio = data["bio"] as? String ?: "",
      occupation = data["occupation"] as? String ?: "",
      education = data["education"] as? String ?: "",
      hometown = data["hometown"] as? String ?: "",
      height = data["height"] as? String ?: "",
      zodiac = data["zodiac"] as? String ?: "",
      datingIntention = data["datingIntention"] as? String ?: "",
      drinking = data["drinking"] as? String ?: "",
      smoking = data["smoking"] as? String ?: "",
      pets = data["pets"] as? String ?: "",
      passions = (data["passions"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
      photos = (data["photos"] as? List<*>)?.filterIsInstance<String>()?.filter { it.startsWith("http://") || it.startsWith("https://") } ?: emptyList(),
      promptQuestion = data["promptQuestion"] as? String ?: "My simple pleasures in life...",
      promptAnswer = data["promptAnswer"] as? String ?: "",
      isOnboardingCompleted = data["isOnboardingCompleted"] as? Boolean ?: false,
      phoneNumber = data["phoneNumber"] as? String ?: "",
      countryCode = data["countryCode"] as? String ?: fallbackCountryCode,
      email = data["email"] as? String ?: "",
      dob = data["dob"] as? String ?: "",
      currentLocationCity = data["currentLocationCity"] as? String ?: "",
      currentLocationCountry = data["currentLocationCountry"] as? String ?: "",
      latitude = (data["latitude"] as? Number)?.toDouble() ?: 0.0,
      longitude = (data["longitude"] as? Number)?.toDouble() ?: 0.0,
      isPhoneVerified = data["isPhoneVerified"] as? Boolean ?: false,
      isAccountDisabled = data["isAccountDisabled"] as? Boolean ?: (data["isPaused"] as? Boolean ?: (data["isProfileHidden"] as? Boolean ?: false)),
      maxDistanceKm = (data["maxDistanceKm"] as? Number)?.toInt() ?: 50,
      minAgePreference = (data["minAgePreference"] as? Number)?.toInt() ?: 18,
      maxAgePreference = (data["maxAgePreference"] as? Number)?.toInt() ?: 35,
      interestedInGender = data["interestedInGender"] as? String ?: "",
      preferDatingIntention = data["preferDatingIntention"] as? String ?: "",
      preferDrinking = data["preferDrinking"] as? String ?: "",
      preferSmoking = data["preferSmoking"] as? String ?: "",
      preferZodiac = data["preferZodiac"] as? String ?: ""
    )
  }

  suspend fun fetchUserByPhone(phoneNumber: String, countryCode: String = "+91"): UserProfile? {
    return fetchOwnProfile("users", countryCode)
  }

  private suspend fun fetchOwnProfile(collection: String, countryCode: String): UserProfile? {
    val uid = PhoneAuthManager().currentUserId ?: return null
    val db = firestore ?: return null
    val data = db.collection(collection).document(uid)
      .get(com.google.firebase.firestore.Source.SERVER).await().data ?: return null
    return parseUserProfileData(uid, data, countryCode).copy(id = uid)
  }

  fun observeUserProfile(userId: String): Flow<UserProfile?> = callbackFlow {
    val db = firestore
    if (db == null) {
      trySend(null)
      close()
      return@callbackFlow
    }

    val docRef = db.collection("users").document(userId)
    val listenerRegistration: ListenerRegistration = docRef.addSnapshotListener { snapshot, error ->
      if (error != null) {
        if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
          Log.w(tag, "Firestore profile listener: Firestore rules are locked or pending. Serving data from local Room database.")
        } else {
          Log.w(tag, "Firestore profile listener notice")
        }
        return@addSnapshotListener
      }
      if (snapshot != null && snapshot.exists()) {
        try {
          val data = snapshot.data
          if (data != null) {
            val profile = parseUserProfileData(snapshot.id, data, "+91")
            trySend(profile)
          }
        } catch (e: Exception) {
          Log.w(tag, "Failed parsing user profile snapshot")
        }
      }
    }

    awaitClose {
      listenerRegistration.remove()
    }
  }

  // ==========================================
  // Real-Time Messaging System
  // ==========================================

  /**
   * Helper to compute deterministic canonical conversation ID between two users.
   */
  fun getCanonicalChatId(userA: String, userB: String): String {
    return com.example.util.EndToEndEncryptionHelper.getConversationId(userA, userB)
  }

  suspend fun sendChatMessage(matchId: String, message: ChatMessage, myUserId: String = ""): Boolean {
    val db = firestore ?: return false
    if (myUserId.isBlank() || matchId.isBlank()) return false
    return try {
      val targetChatId = getCanonicalChatId(myUserId, matchId)
      val recipientId = matchId

      // Profile-level End-to-End Encryption between the two participating profiles
      val encryptedPayload = if (message.text.startsWith("e2e:v1:")) {
        message.text
      } else {
        com.example.util.EndToEndEncryptionHelper.encryptMessage(
          message.text,
          myUserId,
          recipientId
        )
      }

      val msgData = mapOf(
        "id" to message.id,
        "conversationId" to targetChatId,
        "matchId" to matchId,
        "senderId" to message.senderId,
        "recipientId" to recipientId,
        "senderName" to message.senderName,
        "text" to encryptedPayload,
        "photoUri" to null,
        "timestamp" to message.timestamp,
        "isRead" to false,
        "participants" to listOf(myUserId, recipientId).sorted()
      )

      // Write ONLY to the private canonical chat document for this user pair
      db.collection("chats")
        .document(targetChatId)
        .collection("messages")
        .document(message.id)
        .set(msgData)
        .await()

      // Update conversation metadata on the private pair conversation
      db.collection("chats")
        .document(targetChatId)
        .set(
          mapOf(
            "conversationId" to targetChatId,
            "lastMessage" to encryptedPayload,
            "lastMessageTimestamp" to message.timestamp,
            "lastSenderName" to message.senderName,
            "lastSenderId" to message.senderId,
            "participants" to listOf(myUserId, recipientId).sorted()
          ),
          SetOptions.merge()
        )
        .await()

      true
    } catch (e: Exception) {
      if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
        Log.w(tag, "Firestore message send notice: Firestore rules are locked. Stored locally.")
      } else {
        Log.w(tag, "Firestore message send notice")
      }
      false
    }
  }

  suspend fun fetchChatMessages(matchId: String, myUserId: String = ""): List<ChatMessage> {
    val db = firestore ?: return emptyList()
    if (myUserId.isBlank() || matchId.isBlank()) return emptyList()
    return try {
      val targetChatId = getCanonicalChatId(myUserId, matchId)
      val snapshot = db.collection("chats")
        .document(targetChatId)
        .collection("messages")
        .orderBy("timestamp", Query.Direction.ASCENDING)
        .get()
        .await()

      snapshot.documents.mapNotNull { doc ->
        val data = doc.data ?: return@mapNotNull null
        val senderId = data["senderId"] as? String ?: ""
        val recipientId = data["recipientId"] as? String ?: ""
        val isAuthorizedParticipant = (senderId == myUserId || senderId == matchId) &&
            (recipientId.isBlank() || recipientId == myUserId || recipientId == matchId)
        if (!isAuthorizedParticipant) return@mapNotNull null

        val isMine = senderId == myUserId
        val isReadCloud = (data["isRead"] as? Boolean) ?: false
        val rawText = data["text"] as? String ?: ""
        val decryptedText = try {
          com.example.util.EndToEndEncryptionHelper.decryptMessage(
            com.example.KatkatApplication.appContext,
            rawText,
            myUserId,
            matchId
          )
        } catch (e: Exception) {
          Log.w("FirestoreManager", "Error decrypting message")
          rawText
        }

        ChatMessage(
          id = doc.id,
          conversationId = targetChatId,
          matchId = matchId,
          senderId = senderId,
          recipientId = recipientId.ifBlank { if (isMine) matchId else myUserId },
          senderName = (data["senderName"] as? String) ?: (if (isMine) "You" else "Match"),
          text = decryptedText,
          photoUri = data["photoUri"] as? String,
          timestamp = (data["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis(),
          isFromMe = isMine,
          isRead = if (isMine) isReadCloud else true,
          isSending = false,
          isFailed = false
        )
      }
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching chat messages")
      emptyList()
    }
  }

  fun observeChatMessages(matchId: String, myUserId: String = ""): Flow<List<ChatMessage>> = callbackFlow {
    val db = firestore
    if (db == null || myUserId.isBlank() || matchId.isBlank()) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    val targetChatId = getCanonicalChatId(myUserId, matchId)

    val messagesMap = java.util.concurrent.ConcurrentHashMap<String, ChatMessage>()

    fun emitCurrentMessages() {
      val sorted = messagesMap.values.sortedBy { it.timestamp }
      trySend(sorted)
    }

    val collectionRef = db.collection("chats")
      .document(targetChatId)
      .collection("messages")
      .orderBy("timestamp", Query.Direction.ASCENDING)

    val reg = collectionRef.addSnapshotListener { snapshot, error ->
      if (error != null) {
        if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
          Log.w(tag, "Firestore chat listener: rules pending. Serving local.")
        } else {
          Log.w(tag, "Firestore chat listener notice")
        }
        return@addSnapshotListener
      }
      if (snapshot != null) {
        for (doc in snapshot.documents) {
          try {
            val data = doc.data ?: continue
            val senderId = data["senderId"] as? String ?: ""
            val recipientId = data["recipientId"] as? String ?: ""

            // Strict participant verification: only process messages belonging to this authenticated pair
            val isAuthorizedParticipant = (senderId == myUserId || senderId == matchId) &&
              (recipientId.isBlank() || recipientId == myUserId || recipientId == matchId)

            if (!isAuthorizedParticipant) continue

            val isMine = senderId == myUserId
            val isReadCloud = (data["isRead"] as? Boolean) ?: false
            val rawText = data["text"] as? String ?: ""

            // Decrypt message content using participating profile keys
            val decryptedText = com.example.util.EndToEndEncryptionHelper.decryptMessage(
              com.example.KatkatApplication.appContext,
              rawText,
              myUserId,
              matchId
            )

            val chatMessage = ChatMessage(
              id = doc.id,
              matchId = matchId,
              senderId = senderId,
              senderName = data["senderName"] as? String ?: "",
              text = decryptedText,
              photoUri = null,
              timestamp = (data["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis(),
              isFromMe = isMine,
              isRead = if (isMine) true else isReadCloud,
              conversationId = targetChatId,
              currentUserId = myUserId,
              recipientId = if (isMine) matchId else myUserId
            )
            messagesMap[doc.id] = chatMessage
          } catch (e: Exception) {
            Log.w("FirestoreManager", "Error processing chat message")
          }
        }
        emitCurrentMessages()
      }
    }

    awaitClose {
      reg.remove()
    }
  }

  suspend fun markChatMessagesAsRead(matchId: String, myUserId: String = ""): Boolean {
    val db = firestore ?: return false
    if (myUserId.isBlank() || matchId.isBlank()) return false
    return try {
      val targetChatId = getCanonicalChatId(myUserId, matchId)
      val unreadSnapshot = db.collection("chats")
        .document(targetChatId)
        .collection("messages")
        .whereEqualTo("senderId", matchId)
        .whereEqualTo("isRead", false)
        .get()
        .await()

      for (doc in unreadSnapshot.documents) {
        doc.reference.update("isRead", true).await()
      }
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice marking messages as read in cloud")
      false
    }
  }

  suspend fun deleteChatMessages(matchId: String, myUserId: String = ""): Boolean {
    val db = firestore ?: return false
    return try {
      val targetChatId = if (myUserId.isNotBlank() && myUserId != matchId) {
        getCanonicalChatId(myUserId, matchId)
      } else {
        matchId
      }

      val messagesSnapshot = db.collection("chats")
        .document(targetChatId)
        .collection("messages")
        .get()
        .await()

      for (msgDoc in messagesSnapshot.documents) {
        msgDoc.reference.delete().await()
      }

      db.collection("chats").document(targetChatId).delete().await()
      true
    } catch (e: Exception) {
      Log.w(tag, "Failed to clear cloud chat history")
      false
    }
  }

  // ==========================================
  // Real-Time Likes and Mutual Matches Syncing
  // ==========================================

  data class CloudLike(
    val fromUserId: String,
    val toUserId: String,
    val isSuperLike: Boolean,
    val timestamp: Long
  )

  data class CloudMatch(
    val user1Id: String,
    val user2Id: String,
    val matchedTimestamp: Long
  )

  /**
   * Pushes a like or super-like event to Cloud Firestore in real time.
   * Stored under "likes/{fromUserId}_{toUserId}" for fast deterministic lookup and listening.
   */
  suspend fun sendLike(fromUserId: String, toUserId: String, isSuperLike: Boolean = false): Boolean {
    val db = firestore ?: return false
    return try {
      val docId = "${fromUserId}_$toUserId"
      val data = mapOf(
        "fromUserId" to fromUserId,
        "toUserId" to toUserId,
        "isSuperLike" to isSuperLike,
        "timestamp" to System.currentTimeMillis()
      )
      db.collection("likes").document(docId).set(data, SetOptions.merge()).await()
      Log.d(tag, "Cloud like recorded")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice recording cloud like")
      false
    }
  }

  /**
   * Pushes a pass event to Cloud Firestore.
   * Stored under "passes/{fromUserId}_{toUserId}".
   */
  suspend fun sendPass(fromUserId: String, toUserId: String): Boolean {
    val db = firestore ?: return false
    if (fromUserId.isBlank() || toUserId.isBlank()) return false
    return try {
      val docId = "${fromUserId}_$toUserId"
      val data = mapOf(
        "fromUserId" to fromUserId,
        "toUserId" to toUserId,
        "timestamp" to System.currentTimeMillis()
      )
      db.collection("passes").document(docId).set(data, SetOptions.merge()).await()
      Log.d(tag, "Cloud pass recorded")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice recording cloud pass")
      false
    }
  }

  /**
   * Checks if the other user already liked this user in Firestore.
   */
  suspend fun checkMutualLike(fromUserId: String, targetUserId: String): Boolean {
    val db = firestore ?: return false
    return try {
      val reverseDocId = "${targetUserId}_$fromUserId"
      val reverseDoc = db.collection("likes").document(reverseDocId).get().await()
      if (reverseDoc.exists()) {
        return true
      }
      // Also query by from/to fields
      val q = db.collection("likes")
        .whereEqualTo("fromUserId", targetUserId)
        .whereEqualTo("toUserId", fromUserId)
        .limit(1)
        .get()
        .await()
      !q.isEmpty
    } catch (e: Exception) {
      Log.w(tag, "Notice checking mutual like")
      false
    }
  }

  /**
   * Registers a mutual match in Firestore under "matches/{canonicalMatchId}"
   * and inside the match document.
   */
  suspend fun registerMutualMatch(userA: String, userB: String): Boolean {
    val db = firestore ?: return false
    return try {
      val (u1, u2) = if (userA < userB) Pair(userA, userB) else Pair(userB, userA)
      val matchDocId = "${u1}_$u2"
      val now = System.currentTimeMillis()
      val data = mapOf(
        "id" to matchDocId,
        "user1Id" to u1,
        "user2Id" to u2,
        "users" to listOf(u1, u2),
        "matchedTimestamp" to now
      )
      db.collection("matches").document(matchDocId).set(data, SetOptions.merge()).await()
      Log.d(tag, "Cloud mutual match registered")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice registering cloud mutual match")
      false
    }
  }

  /**
   * Listens in real time for any incoming likes sent TO the current user.
   * Whenever another user (e.g. Phone 2) likes the current user (e.g. Phone 1),
   * this callback flow emits immediately.
   */
  fun observeIncomingLikes(myUserId: String): Flow<List<CloudLike>> = callbackFlow {
    val db = firestore
    if (db == null || myUserId.isBlank()) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    val query = db.collection("likes")
      .whereEqualTo("toUserId", myUserId)
      .limit(80)

    val listenerRegistration = query.addSnapshotListener { snapshot, error ->
      if (error != null) {
        Log.w(tag, "observeIncomingLikes notice")
        return@addSnapshotListener
      }
      if (snapshot != null) {
        val likes = snapshot.documents.mapNotNull { doc ->
          try {
            val data = doc.data ?: return@mapNotNull null
            CloudLike(
              fromUserId = data["fromUserId"] as? String ?: return@mapNotNull null,
              toUserId = data["toUserId"] as? String ?: myUserId,
              isSuperLike = data["isSuperLike"] as? Boolean ?: false,
              timestamp = (data["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
          } catch (e: Exception) {
            Log.w("FirestoreManager", "Error parsing incoming like")
            null
          }
        }
        trySend(likes)
      }
    }

    awaitClose {
      listenerRegistration.remove()
    }
  }

  /**
   * Listens in real time for mutual matches involving the current user.
   * Triggers on both Phone 1 and Phone 2 simultaneously when a match is created in Firestore.
   */
  fun observeMutualMatches(myUserId: String): Flow<List<CloudMatch>> = callbackFlow {
    val db = firestore
    if (db == null || myUserId.isBlank()) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    val query = db.collection("matches")
      .whereArrayContains("users", myUserId)
      .limit(80)

    val listenerRegistration = query.addSnapshotListener { snapshot, error ->
      if (error != null) {
        Log.w(tag, "observeMutualMatches notice")
        return@addSnapshotListener
      }
      if (snapshot != null) {
        val matches = snapshot.documents.mapNotNull { doc ->
          try {
            val data = doc.data ?: return@mapNotNull null
            CloudMatch(
              user1Id = data["user1Id"] as? String ?: "",
              user2Id = data["user2Id"] as? String ?: "",
              matchedTimestamp = (data["matchedTimestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
          } catch (e: Exception) {
            Log.w("FirestoreManager", "Error parsing mutual match")
            null
          }
        }
        trySend(matches)
      }
    }

    awaitClose {
      listenerRegistration.remove()
    }
  }

  /**
   * Directly fetches all incoming likes for the current user from Firestore in real time.
   * Invoked during pull-to-sync to refresh the Likes page with latest data.
   */
  suspend fun fetchIncomingLikesNow(myUserId: String): List<CloudLike> {
    val db = firestore ?: return emptyList()
    if (myUserId.isBlank()) return emptyList()
    return try {
      val snapshot = db.collection("likes")
        .whereEqualTo("toUserId", myUserId)
        .limit(80)
        .get()
        .await()
      snapshot.documents.mapNotNull { doc ->
        val data = doc.data ?: return@mapNotNull null
        CloudLike(
          fromUserId = data["fromUserId"] as? String ?: return@mapNotNull null,
          toUserId = data["toUserId"] as? String ?: myUserId,
          isSuperLike = data["isSuperLike"] as? Boolean ?: false,
          timestamp = (data["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
        )
      }
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching incoming likes")
      emptyList()
    }
  }

  /**
   * Directly fetches all mutual matches involving the current user from Firestore in real time.
   * Invoked during pull-to-sync to refresh the Chats/Matches page with latest data.
   */
  suspend fun fetchMutualMatchesNow(myUserId: String): List<CloudMatch> {
    val db = firestore ?: return emptyList()
    if (myUserId.isBlank()) return emptyList()
    return try {
      val snapshot = db.collection("matches")
        .whereArrayContains("users", myUserId)
        .limit(80)
        .get()
        .await()
      snapshot.documents.mapNotNull { doc ->
        val data = doc.data ?: return@mapNotNull null
        val users = (data["users"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        val user1 = data["user1Id"] as? String ?: users.getOrNull(0) ?: ""
        val user2 = data["user2Id"] as? String ?: users.getOrNull(1) ?: ""
        CloudMatch(
          user1Id = user1,
          user2Id = user2,
          matchedTimestamp = (data["matchedTimestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
        )
      }
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching mutual matches")
      emptyList()
    }
  }

  /**
   * Fetches the set of user IDs that the current user has already passed in Firestore.
   */
  suspend fun fetchOutgoingPassedUserIds(myUserId: String): Set<String> {
    val db = firestore ?: return emptySet()
    if (myUserId.isBlank()) return emptySet()
    return try {
      val querySnapshot = db.collection("passes")
        .whereEqualTo("fromUserId", myUserId)
        .get()
        .await()
      querySnapshot.documents.mapNotNull { it.getString("toUserId") }.toSet()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching outgoing passes")
      emptySet()
    }
  }

  /**
   * Fetches the set of user IDs that the current user has already liked in Firestore.
   */
  suspend fun fetchOutgoingLikedUserIds(myUserId: String): Set<String> {
    val db = firestore ?: return emptySet()
    if (myUserId.isBlank()) return emptySet()
    return try {
      val querySnapshot = db.collection("likes")
        .whereEqualTo("fromUserId", myUserId)
        .get()
        .await()
      querySnapshot.documents.mapNotNull { it.getString("toUserId") }.toSet()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching outgoing likes")
      emptySet()
    }
  }

  /**
   * Fetches the set of user IDs with whom the current user already has a mutual match in Firestore.
   */
  suspend fun fetchMutualMatchedUserIds(myUserId: String): Set<String> {
    val db = firestore ?: return emptySet()
    if (myUserId.isBlank()) return emptySet()
    return try {
      val querySnapshot = db.collection("matches")
        .whereArrayContains("users", myUserId)
        .get()
        .await()
      querySnapshot.documents.mapNotNull { doc ->
        val u1 = doc.getString("user1Id")
        val u2 = doc.getString("user2Id")
        if (u1 == myUserId) u2 else u1
      }.filter { it.isNotBlank() }.toSet()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching mutual matched IDs")
      emptySet()
    }
  }

  /**
   * Blocks a user in Cloud Firestore.
   * Records the block and removes the mutual match and likes.
   */
  suspend fun blockUser(fromUserId: String, targetUserId: String): Boolean {
    val db = firestore ?: return false
    if (fromUserId.isBlank() || targetUserId.isBlank()) return false
    return try {
      val docId = "${fromUserId}_$targetUserId"
      val data = mapOf(
        "fromUserId" to fromUserId,
        "blockedUserId" to targetUserId,
        "timestamp" to System.currentTimeMillis()
      )
      db.collection("blocks").document(docId).set(data, SetOptions.merge()).await()

      // Delete mutual match record if existing
      val (u1, u2) = if (fromUserId < targetUserId) Pair(fromUserId, targetUserId) else Pair(targetUserId, fromUserId)
      val matchDocId = "${u1}_$u2"
      try {
        db.collection("matches").document(matchDocId).delete().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting mutual match")
      }

      // Delete like entries between them
      try {
        db.collection("likes").document("${fromUserId}_$targetUserId").delete().await()
        db.collection("likes").document("${targetUserId}_$fromUserId").delete().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting like entries")
      }

      true
    } catch (e: Exception) {
      Log.w(tag, "Notice blocking user")
      false
    }
  }

  /**
   * Reports a user profile in Cloud Firestore for trust & safety review.
   */
  suspend fun reportUser(
    reportingUserId: String,
    reportedUserId: String,
    reason: String,
    details: String = ""
  ): Boolean {
    val db = firestore ?: return false
    if (reportingUserId.isBlank() || reportedUserId.isBlank()) return false
    return try {
      val reportId = "report_${reportingUserId}_${reportedUserId}_${System.currentTimeMillis()}"
      val data = mapOf(
        "id" to reportId,
        "reportingUserId" to reportingUserId,
        "reportedUserId" to reportedUserId,
        "reason" to reason,
        "details" to details,
        "timestamp" to System.currentTimeMillis(),
        "status" to "PENDING_REVIEW"
      )
      db.collection("reports").document(reportId).set(data, SetOptions.merge()).await()
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice reporting user in cloud")
      false
    }
  }

  /**
   * Unmatches two users in Cloud Firestore, removing the match document, mutual likes, and chat messages.
   */
  suspend fun unmatchUser(userA: String, userB: String): Boolean {
    val db = firestore ?: return false
    if (userA.isBlank() || userB.isBlank()) return false
    return try {
      val (u1, u2) = if (userA < userB) Pair(userA, userB) else Pair(userB, userA)
      val matchDocId = "${u1}_$u2"
      try {
        db.collection("matches").document(matchDocId).delete().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting match document")
      }
      try {
        db.collection("likes").document("${userA}_$userB").delete().await()
        db.collection("likes").document("${userB}_$userA").delete().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting like entries")
      }
      deleteChatMessages(userB, userA)
      Log.d(tag, "Cloud unmatch completed between")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice unmatching in cloud")
      false
    }
  }

  /**
   * Fetches all user IDs that either:
   * 1. The current user has blocked (outgoing)
   * 2. Have blocked the current user (incoming)
   * Ensures two-way blocking everywhere in discovery and chats.
   */
  suspend fun fetchAllBlockedOrBlockingUserIds(myUserId: String): Set<String> {
    val db = firestore ?: return emptySet()
    if (myUserId.isBlank()) return emptySet()
    return try {
      val blockedByMe = db.collection("blocks")
        .whereEqualTo("fromUserId", myUserId)
        .get()
        .await()
        .documents
        .mapNotNull { it.getString("blockedUserId") }

      val blockingMe = db.collection("blocks")
        .whereEqualTo("blockedUserId", myUserId)
        .get()
        .await()
        .documents
        .mapNotNull { it.getString("fromUserId") }

      (blockedByMe + blockingMe).filter { it.isNotBlank() }.toSet()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching blocked users")
      emptySet()
    }
  }

  /**
   * Listens in real time for any blocks involving the current user (incoming or outgoing).
   */
  fun observeBlockedUserIds(myUserId: String): Flow<Set<String>> = callbackFlow {
    val db = firestore
    if (db == null || myUserId.isBlank()) {
      trySend(emptySet())
      close()
      return@callbackFlow
    }

    var outgoingBlocked = setOf<String>()
    var incomingBlocked = setOf<String>()

    fun emitCombined() {
      trySend(outgoingBlocked + incomingBlocked)
    }

    val reg1 = db.collection("blocks")
      .whereEqualTo("fromUserId", myUserId)
      .addSnapshotListener { snapshot, error ->
        if (error == null && snapshot != null) {
          outgoingBlocked = snapshot.documents.mapNotNull { it.getString("blockedUserId") }.toSet()
          emitCombined()
        }
      }

    val reg2 = db.collection("blocks")
      .whereEqualTo("blockedUserId", myUserId)
      .addSnapshotListener { snapshot, error ->
        if (error == null && snapshot != null) {
          incomingBlocked = snapshot.documents.mapNotNull { it.getString("fromUserId") }.toSet()
          emitCombined()
        }
      }

    awaitClose {
      reg1.remove()
      reg2.remove()
    }
  }

  // ==========================================
  // Discovery Profiles Real-Time Syncing
  // ==========================================

  suspend fun unpublishUserFromDiscovery(userId: String): Boolean {
    val db = firestore ?: return false
    if (userId != PhoneAuthManager().currentUserId) return false
    return try {
      db.runBatch { batch ->
        batch.delete(db.collection("discovery_index").document(userId))
        batch.delete(db.collection("discovery_profiles").document(userId))
      }.await()
      try {
        db.collection("discovery_profile").document(userId).delete().await()
      } catch (e: Exception) {
        Log.w("FirestoreManager", "Error deleting from legacy discovery_profile")
      }
      Log.d(tag, "User unpublished from discovery_profiles")
      true
    } catch (e: Exception) {
      Log.w(tag, "Notice unpublishing user from discovery")
      false
    }
  }

  suspend fun publishUserToDiscovery(profile: UserProfile): Boolean {
    val db = firestore ?: return false
    if (profile.id != PhoneAuthManager().currentUserId) return false
    if (profile.isAccountDisabled || !profile.isOnboardingCompleted || profile.age !in 18..80) {
      return unpublishUserFromDiscovery(profile.id)
    }
    return try {
      val cloudPhotos = profile.photos.filter { it.startsWith("https://") }
      val data = mapOf(
        "id" to profile.id,
        "name" to profile.name,
        "age" to profile.age,
        "gender" to profile.gender,
        "isOnboardingCompleted" to true,
        "latitude" to kotlin.math.round(profile.latitude * 10) / 10,
        "longitude" to kotlin.math.round(profile.longitude * 10) / 10,
        "occupation" to profile.occupation.ifBlank { "Katkat Member" },
        "company" to profile.education,
        "education" to profile.education,
        "location" to profile.currentLocationCity.ifBlank { profile.hometown.ifBlank { "Nearby" } },
        "bio" to profile.bio,
        "photos" to cloudPhotos,
        "promptQuestion" to profile.promptQuestion,
        "promptAnswer" to profile.promptAnswer,
        "passions" to profile.passions,
        "zodiac" to profile.zodiac,
        "height" to profile.height,
        "datingIntention" to profile.datingIntention,
        "drinking" to profile.drinking,
        "smoking" to profile.smoking,
        "pets" to profile.pets,
        "anthemSong" to "",
        "anthemArtist" to "",
        "isVerified" to profile.isPhoneVerified,
        "likedMe" to false,
        "updatedAt" to System.currentTimeMillis()
      )
      db.runBatch { batch ->
        batch.set(db.collection("discovery_profiles").document(profile.id), data)
        batch.set(db.collection("discovery_index").document(profile.id), mapOf("updatedAt" to data.getValue("updatedAt")))
      }.await()
      // Clean up legacy collection "discovery_profile" if a document was created there previously
      try {
        db.collection("discovery_profile").document(profile.id).delete().await()
      } catch (e: Exception) {
        Log.w(tag, "Error deleting legacy discovery_profile document")
      }
      true
    } catch (e: Exception) {
      Log.w(tag, "Failed to publish user to discovery")
      false
    }
  }

  /**
   * Fetches all permanently deleted user IDs to exclude from Discover, Matches, and Chat interactions.
   */
  suspend fun fetchAllDeletedAccountUserIds(): Set<String> {
    val db = firestore ?: return emptySet()
    return try {
      val docs = db.collection("deleted_ids").whereEqualTo("deleted", true).get().await().documents
      docs.map { it.id }.filter { it.isNotBlank() }.toSet()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching deleted accounts")
      emptySet()
    }
  }

  /**
   * Observes deleted account IDs in real time so deletions are immediately synchronized.
   */
  fun observeDeletedAccountIds(): Flow<Set<String>> = callbackFlow {
    val db = firestore
    if (db == null) {
      trySend(emptySet())
      close()
      return@callbackFlow
    }
    val listener = db.collection("deleted_ids")
      .whereEqualTo("deleted", true)
      .addSnapshotListener { snapshot, error ->
        if (error != null) {
          Log.w(tag, "observeDeletedAccountIds notice")
          return@addSnapshotListener
        }
        val ids = snapshot?.documents?.mapNotNull { it.id }?.filter { it.isNotBlank() }?.toSet().orEmpty()
        trySend(ids)
      }
    awaitClose { listener.remove() }
  }

  /**
   * Calculates the distance between two coordinates using the Haversine formula (in Kilometers).
   */
  fun calculateDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    if (lat1 == 0.0 || lon1 == 0.0 || lat2 == 0.0 || lon2 == 0.0) return 0.0
    val r = 6371.0 // Earth radius in km
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2) * Math.sin(dLon / 2)
    val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    return r * c
  }

  private suspend fun visibleProfiles(db: FirebaseFirestore, index: QuerySnapshot, uid: String) = coroutineScope {
    // Request each profile from the server so a blocked or paused member cannot
    // be returned from an old Firestore cache. Bound concurrent requests.
    index.documents.filterNot { it.id == uid }.chunked(8).flatMap { page ->
      page.map { entry ->
        async {
          try {
            db.collection("discovery_profiles").document(entry.id).get(Source.SERVER).await()
          } catch (e: FirebaseFirestoreException) {
            if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            null
          }
        }
      }.awaitAll().filterNotNull()
    }
  }

  suspend fun fetchAllCommunityProfiles(
    excludeUserId: String,
    userLatitude: Double = 0.0,
    userLongitude: Double = 0.0,
    maxDistanceKm: Int = 0
  ): List<DatingProfile> {
    val db = firestore ?: return emptyList()
    return try {
      val deletedUserIds = fetchAllDeletedAccountUserIds()
      val snapshot = db.collection("discovery_index")
        .limit(120)
        .get()
        .await()
      visibleProfiles(db, snapshot, excludeUserId).mapNotNull { doc ->
        if (doc.id == excludeUserId || deletedUserIds.contains(doc.id)) return@mapNotNull null
        val data = doc.data ?: return@mapNotNull null
        if (data["isAccountDisabled"] == true || data["isPaused"] == true || data["isProfileHidden"] == true || data["isDeleted"] == true) return@mapNotNull null
        val name = data["name"] as? String ?: return@mapNotNull null
        if (name.isBlank()) return@mapNotNull null

        val candLat = (data["latitude"] as? Number)?.toDouble() ?: 0.0
        val candLon = (data["longitude"] as? Number)?.toDouble() ?: 0.0

        val candidateDistance = if (userLatitude != 0.0 && userLongitude != 0.0 && candLat != 0.0 && candLon != 0.0) {
          calculateDistanceKm(userLatitude, userLongitude, candLat, candLon)
        } else {
          0.0
        }

        // Distance condition: If a maximum distance is configured and candidate exceeds it, filter candidate out
        if (maxDistanceKm > 0 && candidateDistance > 0.0 && candidateDistance > maxDistanceKm) {
          return@mapNotNull null
        }

        // Location privacy: Mask exact coordinates and format approximate distance for safety
        val privacyMaskedLocation = when {
          candidateDistance in 0.01..1.0 -> "Less than 1 km away"
          candidateDistance > 1.0 -> "${Math.round(candidateDistance)} km away"
          else -> data["location"] as? String ?: "Nearby"
        }

        val photos = (data["photos"] as? List<*>)?.filterIsInstance<String>()?.filter { it.startsWith("http://") || it.startsWith("https://") } ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        DatingProfile(
          id = doc.id,
          name = name,
          age = (data["age"] as? Number)?.toInt()?.takeIf { it in 18..80 } ?: return@mapNotNull null,
          gender = data["gender"] as? String ?: "",
          occupation = data["occupation"] as? String ?: "",
          company = data["education"] as? String ?: "",
          education = data["education"] as? String ?: "",
          location = privacyMaskedLocation,
          latitude = 0.0, // Exact coordinates hidden for privacy
          longitude = 0.0, // Exact coordinates hidden for privacy
          bio = data["bio"] as? String ?: "",
          photos = photos,
          promptQuestion = data["promptQuestion"] as? String ?: "",
          promptAnswer = data["promptAnswer"] as? String ?: "",
          passions = (data["passions"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
          zodiac = data["zodiac"] as? String ?: "",
          height = data["height"] as? String ?: "",
          datingIntention = data["datingIntention"] as? String ?: "",
          drinking = data["drinking"] as? String ?: "",
          smoking = data["smoking"] as? String ?: "",
          pets = data["pets"] as? String ?: "",
          anthemSong = "",
          anthemArtist = "",
          isVerified = data["isVerified"] == true,
          likedMe = false,
          isAccountDisabled = data["isAccountDisabled"] as? Boolean ?: (data["isPaused"] as? Boolean ?: (data["isProfileHidden"] as? Boolean ?: false))
        )
      }
    } catch (e: Exception) {
      Log.w(tag, "Failed to fetch community profiles")
      emptyList()
    }
  }

  /**
   * Observes all community users in real time so paused, hidden, or deleted profiles
   * are immediately pushed out of other users' Discover and "Likes You" feeds without refresh.
   */
  fun observeCommunityProfiles(excludeUserId: String): Flow<List<DatingProfile>> = callbackFlow {
    val db = firestore
    if (db == null) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    var refresh: Job? = null
    val listener = db.collection("discovery_index")
      .limit(60)
      .addSnapshotListener { snapshot, error ->
        refresh?.cancel()
        if (error != null) {
          trySend(emptyList())
          return@addSnapshotListener
        }
        if (snapshot != null) refresh = launch {
          val documents = try {
            visibleProfiles(db, snapshot, excludeUserId)
          } catch (_: FirebaseFirestoreException) {
            trySend(emptyList())
            return@launch
          }
          val profiles = documents.mapNotNull { doc ->
            if (doc.id == excludeUserId) return@mapNotNull null
            val data = doc.data ?: return@mapNotNull null
            val name = data["name"] as? String ?: return@mapNotNull null
            if (name.isBlank()) return@mapNotNull null

            val isDisabled = data["isAccountDisabled"] as? Boolean ?: (data["isPaused"] as? Boolean ?: (data["isProfileHidden"] as? Boolean ?: false))
            val isDeleted = data["isDeleted"] as? Boolean ?: false
            val isVip = (data["isVip"] as? Boolean) ?: ((data["activePlan"] as? String) == "TIER_2" || (data["activePlanTier"] as? String) == "TIER_2")

            val photos = (data["photos"] as? List<*>)?.filterIsInstance<String>()?.filter { it.startsWith("http://") || it.startsWith("https://") } ?: emptyList()

            @Suppress("UNCHECKED_CAST")
            DatingProfile(
              id = doc.id,
              name = name,
              age = (data["age"] as? Number)?.toInt()?.takeIf { it in 18..80 } ?: return@mapNotNull null,
              gender = data["gender"] as? String ?: "",
              occupation = data["occupation"] as? String ?: "",
              company = data["education"] as? String ?: "",
              education = data["education"] as? String ?: "",
              location = data["location"] as? String ?: "Nearby",
              latitude = 0.0,
              longitude = 0.0,
              bio = data["bio"] as? String ?: "",
              photos = photos,
              promptQuestion = data["promptQuestion"] as? String ?: "",
              promptAnswer = data["promptAnswer"] as? String ?: "",
              passions = (data["passions"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
              zodiac = data["zodiac"] as? String ?: "",
              height = data["height"] as? String ?: "",
              datingIntention = data["datingIntention"] as? String ?: "",
              drinking = data["drinking"] as? String ?: "",
              smoking = data["smoking"] as? String ?: "",
              pets = data["pets"] as? String ?: "",
              anthemSong = "",
              anthemArtist = "",
              isVerified = data["isVerified"] == true,
              likedMe = false,
              isAccountDisabled = isDisabled || isDeleted,
              isVip = isVip
            )
          }
          trySend(profiles)
        }
      }

    awaitClose { listener.remove(); refresh?.cancel() }
  }

  // ==========================================
  // Subscription Plan & Swipe Syncing
  // ==========================================

  /**
   * Persists the user's active subscription plan, complete plan details,
   * and total swipes used to the Cloud Firestore backend.
   */
  suspend fun syncSubscriptionState(userId: String, subscription: SubscriptionState): Boolean {
    val db = firestore ?: return false
    if (userId.isBlank()) return false
    return try {
      val tier = subscription.currentTier
      val subData = mapOf(
        "userId" to userId,
        "activePlanTier" to tier.name,
        "planTitle" to tier.title,
        "planSubtitle" to tier.subtitle,
        "planTagline" to tier.tagline,
        "planBadge" to tier.badge,
        "swipesUsedThisMonth" to subscription.swipesUsedThisMonth,
        "dailySwipesLimit" to tier.dailySwipes,
        "monthlySwipesLimit" to tier.monthlySwipes,
        "superLikesPerDay" to tier.superLikesPerDay,
        "rewindsPerDay" to tier.rewindsPerDay,
        "remainingSwipes" to subscription.remainingSwipes,
        "hasReachedLimit" to subscription.hasReachedLimit,
        "priceMonthly" to tier.priceMonthly,
        "priceYearly" to tier.priceYearly,
        "yearlySavings" to tier.yearlySavings,
        "effectiveMonthlyPrice" to tier.effectiveMonthlyPrice,
        "savingsPercent" to tier.savingsPercent,
        "isAnnualBilling" to subscription.isAnnualBilling,
        "subscriptionExpiryDate" to subscription.subscriptionExpiryDate,
        "perks" to tier.perks,
        "currentMonthKey" to subscription.currentMonthKey,
        "updatedAt" to System.currentTimeMillis()
      )

      // 1. Store in user's root document for fast query & discovery integration
      db.collection("users")
        .document(userId)
        .set(
          mapOf(
            "activePlan" to tier.name,
            "activePlanTitle" to tier.title,
            "activePlanSubtitle" to tier.subtitle,
            "swipesUsedThisMonth" to subscription.swipesUsedThisMonth,
            "dailySwipesLimit" to tier.dailySwipes,
            "monthlySwipesLimit" to tier.monthlySwipes,
            "remainingSwipes" to subscription.remainingSwipes,
            "subscriptionExpiryDate" to subscription.subscriptionExpiryDate,
            "isVip" to (tier == SubscriptionTier.TIER_2),
            "subscriptionDetails" to subData,
            "subscriptionUpdatedAt" to System.currentTimeMillis()
          ),
          SetOptions.merge()
        )
        .await()

      // 2. Store dedicated subscription sub-document
      db.collection("users")
        .document(userId)
        .collection("subscription")
        .document("current")
        .set(subData, SetOptions.merge())
        .await()

      Log.d(tag, "Successfully synced subscription state for user")
      true
    } catch (e: Exception) {
      Log.w(tag, "Failed to sync subscription to cloud")
      false
    }
  }

  suspend fun fetchSubscriptionState(userId: String): SubscriptionState? {
    val db = firestore ?: return null
    if (userId.isBlank()) return null
    return try {
      val doc = db.collection("users")
        .document(userId)
        .collection("subscription")
        .document("current")
        .get()
        .await()

      if (!doc.exists()) {
        // Check user document fallback
        val userDoc = db.collection("users").document(userId).get().await()
        val tierName = userDoc.getString("activePlan") ?: return null
        val tier = try { SubscriptionTier.valueOf(tierName) } catch (_: Exception) { SubscriptionTier.FREE }
        val swipesUsed = (userDoc.get("swipesUsedThisMonth") as? Number)?.toInt() ?: 0
        val expiry = userDoc.getString("subscriptionExpiryDate") ?: ""
        return SubscriptionState(
          currentTier = tier,
          swipesUsedThisMonth = swipesUsed,
          subscriptionExpiryDate = expiry
        )
      }

      val data = doc.data ?: return null
      val tierName = data["activePlanTier"] as? String ?: SubscriptionTier.FREE.name
      val tier = try { SubscriptionTier.valueOf(tierName) } catch (_: Exception) { SubscriptionTier.FREE }
      val swipesUsed = (data["swipesUsedThisMonth"] as? Number)?.toInt() ?: 0
      val monthKey = data["currentMonthKey"] as? String ?: ""
      val isAnnual = data["isAnnualBilling"] as? Boolean ?: false
      val expiry = data["subscriptionExpiryDate"] as? String ?: ""

      SubscriptionState(
        currentTier = tier,
        swipesUsedThisMonth = swipesUsed,
        currentMonthKey = monthKey,
        isAnnualBilling = isAnnual,
        subscriptionExpiryDate = expiry
      )
    } catch (e: Exception) {
      Log.w(tag, "Failed to fetch cloud subscription")
      null
    }
  }

  fun observeSubscriptionState(userId: String): Flow<SubscriptionState?> = callbackFlow {
    val db = firestore
    if (db == null || userId.isBlank()) {
      trySend(null)
      close()
      return@callbackFlow
    }

    val listener = db.collection("users")
      .document(userId)
      .collection("subscription")
      .document("current")
      .addSnapshotListener { snapshot, error ->
        if (error != null) {
          Log.w(tag, "Subscription observation error")
          return@addSnapshotListener
        }
        if (snapshot != null && snapshot.exists()) {
          val data = snapshot.data
          if (data != null) {
            val tierName = data["activePlanTier"] as? String ?: SubscriptionTier.FREE.name
            val tier = try { SubscriptionTier.valueOf(tierName) } catch (_: Exception) { SubscriptionTier.FREE }
            val swipesUsed = (data["swipesUsedThisMonth"] as? Number)?.toInt() ?: 0
            val monthKey = data["currentMonthKey"] as? String ?: ""
            val isAnnual = data["isAnnualBilling"] as? Boolean ?: false
            val expiry = data["subscriptionExpiryDate"] as? String ?: ""

            trySend(
              SubscriptionState(
                currentTier = tier,
                swipesUsedThisMonth = swipesUsed,
                currentMonthKey = monthKey,
                isAnnualBilling = isAnnual,
                subscriptionExpiryDate = expiry
              )
            )
          }
        }
      }

    awaitClose {
      listener.remove()
    }
  }

  /**
   * Fetches the dynamic list of subscription plans configured on the Firestore backend.
   * Reads from the "plans" collection (documents: free, plus, vip).
   * Ensures pricing is completely dynamic from database and never hardcoded.
   */
  suspend fun fetchSubscriptionPlans(): List<com.example.data.model.SubscriptionPlan> {
    val db = firestore ?: return com.example.data.model.SubscriptionPlan.defaultPlans()
    return try {
      val snapshot = db.collection("plans").get().await()
      if (snapshot.isEmpty) {
        return com.example.data.model.SubscriptionPlan.defaultPlans()
      }
      val parsed = parsePlansFromSnapshot(snapshot)
      if (parsed.isNotEmpty()) parsed else com.example.data.model.SubscriptionPlan.defaultPlans()
    } catch (e: Exception) {
      Log.w(tag, "Notice fetching dynamic subscription plans from cloud")
      com.example.data.model.SubscriptionPlan.defaultPlans()
    }
  }

  fun observeSubscriptionPlans(): Flow<List<com.example.data.model.SubscriptionPlan>> = callbackFlow {
    val db = firestore
    if (db == null) {
      trySend(com.example.data.model.SubscriptionPlan.defaultPlans())
      close()
      return@callbackFlow
    }

    val listener = db.collection("plans")
      .addSnapshotListener { snapshot, error ->
        if (error != null) {
          Log.w(tag, "Subscription plans observation error")
          trySend(com.example.data.model.SubscriptionPlan.defaultPlans())
          return@addSnapshotListener
        }
        if (snapshot == null || snapshot.isEmpty) {
          trySend(com.example.data.model.SubscriptionPlan.defaultPlans())
        } else {
          val plans = parsePlansFromSnapshot(snapshot)
          trySend(if (plans.isNotEmpty()) plans else com.example.data.model.SubscriptionPlan.defaultPlans())
        }
      }

    awaitClose {
      listener.remove()
    }
  }

  private fun parsePlansFromSnapshot(snapshot: QuerySnapshot): List<com.example.data.model.SubscriptionPlan> {
    return snapshot.documents.mapNotNull { doc ->
      val data = doc.data ?: return@mapNotNull null
      val docId = doc.id.trim().lowercase()
      val tierStr = (data["tier"] as? String ?: docId).trim().lowercase()
      val tier = when {
        docId == "vip" || docId == "tier_2" || tierStr.contains("vip") || tierStr.contains("2") -> SubscriptionTier.TIER_2
        docId == "plus" || docId == "tier_1" || tierStr.contains("plus") || tierStr.contains("1") -> SubscriptionTier.TIER_1
        else -> SubscriptionTier.FREE
      }

      fun extractInt(vararg keys: String, default: Int): Int {
        for (key in keys) {
          val v = data[key]
          if (v is Number) return v.toInt()
          if (v is String) {
            val digits = v.filter { it.isDigit() }
            if (digits.isNotBlank()) {
              digits.toIntOrNull()?.let { return it }
            }
          }
        }
        return default
      }

      fun extractString(vararg keys: String, default: String): String {
        for (key in keys) {
          val v = data[key]?.toString()?.trim()
          if (!v.isNullOrBlank()) return v
        }
        return default
      }

      val monthlyAmt = extractInt(
        "priceMonthlyAmount", "monthlyPriceAmount", "price_monthly_amount",
        "monthlyPrice", "priceMonthly", "amountMonthly", "monthly_price", "price", "amount",
        default = tier.priceMonthlyAmount
      )

      val yearlyAmt = extractInt(
        "priceYearlyAmount", "yearlyPriceAmount", "price_yearly_amount",
        "yearlyPrice", "priceYearly", "amountYearly", "yearly_price", "annualPrice",
        default = tier.priceYearlyAmount
      )

      val priceMonthlyStr = extractString(
        "priceMonthly", "price_monthly",
        default = if (monthlyAmt == 0) "Free" else "₹$monthlyAmt/mo"
      )

      val priceYearlyStr = extractString(
        "priceYearly", "price_yearly",
        default = if (yearlyAmt == 0) "Free" else "₹$yearlyAmt/yr"
      )

      val effectiveMonthly = extractString(
        "effectiveMonthlyPrice", "effective_monthly_price",
        default = if (yearlyAmt > 0) "₹${yearlyAmt / 12}/mo" else tier.effectiveMonthlyPrice
      )

      val savings = extractString(
        "yearlySavings", "yearly_savings",
        default = if (monthlyAmt > 0 && yearlyAmt > 0 && (monthlyAmt * 12) > yearlyAmt) "Save ₹${(monthlyAmt * 12) - yearlyAmt} / year" else tier.yearlySavings
      )

      val perksRaw = data["features"] ?: data["perks"] ?: data["benefits"]
      val parsedFeatures: List<com.example.data.model.PlanFeature> = when (perksRaw) {
        is List<*> -> perksRaw.map { com.example.data.model.PlanFeature.parse(it) }
        is Map<*, *> -> perksRaw.values.map { com.example.data.model.PlanFeature.parse(it) }
        is String -> perksRaw.split(",").map { com.example.data.model.PlanFeature.parse(it.trim()) }
        else -> tier.perks.map { com.example.data.model.PlanFeature.parse(it) }
      }.filter { it.text.isNotBlank() }

      val extractedSubtitle = extractString("subtitle", "description", default = "")
      val cleanSubtitle = if (
        extractedSubtitle.equals("Explore", ignoreCase = true) ||
        extractedSubtitle.equals("Connect", ignoreCase = true) ||
        extractedSubtitle.equals("Stand Out", ignoreCase = true)
      ) "" else extractedSubtitle

      val extractedTagline = extractString("tagline", default = "")
      val cleanTagline = if (
        extractedTagline.contains("Explore and connect", ignoreCase = true) ||
        extractedTagline.contains("More matches, less waiting", ignoreCase = true) ||
        extractedTagline.contains("Get more visibility and control", ignoreCase = true)
      ) "" else extractedTagline

      com.example.data.model.SubscriptionPlan(
        id = doc.id,
        tier = tier,
        title = extractString("title", "name", "planName", "plan_name", default = tier.title),
        subtitle = cleanSubtitle,
        tagline = cleanTagline,
        badge = extractString("badge", default = tier.badge),
        dailySwipes = extractInt("dailySwipes", "daily_swipes", "swipes", default = tier.dailySwipes),
        monthlySwipes = extractInt("monthlySwipes", "monthly_swipes", default = tier.monthlySwipes),
        superLikesPerDay = extractString("superLikesPerDay", "super_likes", default = tier.superLikesPerDay),
        rewindsPerDay = extractString("rewindsPerDay", "rewinds", default = tier.rewindsPerDay),
        priceMonthly = priceMonthlyStr,
        priceMonthlyAmount = monthlyAmt,
        priceYearly = priceYearlyStr,
        priceYearlyAmount = yearlyAmt,
        yearlySavings = savings,
        effectiveMonthlyPrice = effectiveMonthly,
        savingsPercent = extractString("savingsPercent", default = tier.savingsPercent),
        seeWhoLikedYou = (data["seeWhoLikedYou"] as? Boolean) ?: tier.seeWhoLikedYou,
        adFree = (data["adFree"] as? Boolean) ?: tier.adFree,
        perks = parsedFeatures.map { it.text },
        featuresList = parsedFeatures,
        isBackendProvided = true
      )
    }.sortedBy { it.tier.ordinal }
  }

  /**
   * Records a completed or failed payment transaction to Firestore under user payments and audit logs.
   */
  suspend fun recordPaymentTransaction(userId: String, transaction: com.example.data.model.PaymentTransaction): Boolean {
    val db = firestore ?: return false
    if (userId.isBlank()) return false
    return try {
      val data = mapOf(
        "transactionId" to transaction.transactionId,
        "userId" to userId,
        "tier" to transaction.tier.name,
        "isAnnual" to transaction.isAnnual,
        "amountInRupees" to transaction.amountInRupees,
        "method" to transaction.method.name,
        "status" to transaction.status.name,
        "timestamp" to transaction.timestamp,
        "upiId" to transaction.upiId,
        "cardLast4" to transaction.cardLast4,
        "failureReason" to transaction.failureReason,
        "razorpayPaymentId" to transaction.razorpayPaymentId,
        "razorpayOrderId" to transaction.razorpayOrderId
      )

      db.collection("users")
        .document(userId)
        .collection("payments")
        .document(transaction.transactionId)
        .set(data, SetOptions.merge())
        .await()

      db.collection("payments")
        .document(transaction.transactionId)
        .set(data, SetOptions.merge())
        .await()

      true
    } catch (e: Exception) {
      Log.w(tag, "Failed to record payment transaction in Firestore")
      false
    }
  }

  /**
   * Pushes a notification to a specific user's notifications collection in Firestore.
   */
  suspend fun sendNotification(targetUserId: String, notification: KatkatNotification): Boolean {
    val db = firestore ?: return false
    if (targetUserId.isBlank()) return false
    return try {
      val data = mapOf(
        "id" to notification.id,
        "userId" to targetUserId,
        "type" to notification.type.name,
        "title" to notification.title,
        "message" to notification.message,
        "timestamp" to notification.timestamp,
        "isRead" to notification.isRead,
        "senderProfileId" to notification.senderProfileId,
        "senderProfileName" to notification.senderProfileName,
        "senderAvatarUrl" to notification.senderAvatarUrl,
        "deepLinkTarget" to notification.deepLinkTarget
      )
      db.collection("users")
        .document(targetUserId)
        .collection("notifications")
        .document(notification.id)
        .set(data, SetOptions.merge())
        .await()
      Log.d(tag, "Notification sent to")
      true
    } catch (e: Exception) {
      Log.w(tag, "Failed to send notification to")
      false
    }
  }

  /**
   * Observes incoming notifications for the current user in real time.
   */
  fun observeNotifications(userId: String): Flow<List<KatkatNotification>> = callbackFlow {
    val db = firestore
    if (db == null || userId.isBlank()) {
      trySend(emptyList())
      close()
      return@callbackFlow
    }

    val listener = db.collection("users")
      .document(userId)
      .collection("notifications")
      .orderBy("timestamp", Query.Direction.DESCENDING)
      .limit(50)
      .addSnapshotListener { snapshot, error ->
        if (error != null) {
          Log.w(tag, "Notification observation notice")
          return@addSnapshotListener
        }
        if (snapshot != null) {
          val list = snapshot.documents.mapNotNull { doc ->
            try {
              val d = doc.data ?: return@mapNotNull null
              KatkatNotification(
                id = doc.id,
                userId = d["userId"] as? String ?: userId,
                type = try {
                  KatkatNotificationType.valueOf(d["type"] as? String ?: "")
                } catch (_: Exception) {
                  KatkatNotificationType.SYSTEM_NOTIFICATION
                },
                title = d["title"] as? String ?: "",
                message = d["message"] as? String ?: "",
                timestamp = (d["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis(),
                isRead = d["isRead"] as? Boolean ?: false,
                senderProfileId = d["senderProfileId"] as? String,
                senderProfileName = d["senderProfileName"] as? String,
                senderAvatarUrl = d["senderAvatarUrl"] as? String,
                deepLinkTarget = d["deepLinkTarget"] as? String
              )
            } catch (e: Exception) {
              null
            }
          }
          trySend(list)
        }
      }

    awaitClose {
      listener.remove()
    }
  }

  /**
   * Marks a single notification as read in Firestore.
   */
  suspend fun markNotificationReadInCloud(userId: String, notificationId: String) {
    val db = firestore ?: return
    if (userId.isBlank() || notificationId.isBlank()) return
    try {
      db.collection("users")
        .document(userId)
        .collection("notifications")
        .document(notificationId)
        .update("isRead", true)
        .await()
    } catch (e: Exception) {
      Log.w(tag, "Notice marking notification read in cloud")
    }
  }

  /**
   * Marks all notifications as read in Firestore.
   */
  suspend fun markAllNotificationsReadInCloud(userId: String) {
    val db = firestore ?: return
    if (userId.isBlank()) return
    try {
      val docs = db.collection("users")
        .document(userId)
        .collection("notifications")
        .whereEqualTo("isRead", false)
        .get()
        .await()
      for (doc in docs.documents) {
        doc.reference.update("isRead", true).await()
      }
    } catch (e: Exception) {
      Log.w(tag, "Notice marking all notifications read in cloud")
    }
  }

  /**
   * Deletes a notification from Firestore.
   */
  suspend fun deleteNotificationInCloud(userId: String, notificationId: String) {
    val db = firestore ?: return
    if (userId.isBlank() || notificationId.isBlank()) return
    try {
      db.collection("users")
        .document(userId)
        .collection("notifications")
        .document(notificationId)
        .delete()
        .await()
    } catch (e: Exception) {
      Log.w(tag, "Notice deleting notification in cloud")
    }
  }

  /**
   * Clears all notifications for a user in Firestore.
   */
  suspend fun clearAllNotificationsInCloud(userId: String) {
    val db = firestore ?: return
    if (userId.isBlank()) return
    try {
      val docs = db.collection("users")
        .document(userId)
        .collection("notifications")
        .get()
        .await()
      for (doc in docs.documents) {
        doc.reference.delete().await()
      }
    } catch (e: Exception) {
      Log.w(tag, "Notice clearing all notifications in cloud")
    }
  }
}

