package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DatingDao {
  // Profiles
  @Query("SELECT * FROM dating_profiles WHERE isLikedByMe = 0 AND isPassedByMe = 0 AND isSuperLikedByMe = 0 AND isMutualMatch = 0 AND isAccountDisabled = 0 AND (:excludeUserId IS NULL OR id != :excludeUserId) ORDER BY id ASC")
  fun getActiveDeckProfiles(excludeUserId: String? = null): Flow<List<ProfileEntity>>

  @Query("SELECT * FROM dating_profiles WHERE isLikedByMe = 0 AND isPassedByMe = 0 AND isSuperLikedByMe = 0 AND isMutualMatch = 0 AND isAccountDisabled = 0 AND (:excludeUserId IS NULL OR id != :excludeUserId) ORDER BY id ASC LIMIT :limit OFFSET :offset")
  suspend fun getActiveDeckProfilesPaged(excludeUserId: String? = null, limit: Int, offset: Int): List<ProfileEntity>

  @Query("SELECT COUNT(*) FROM dating_profiles WHERE isLikedByMe = 0 AND isPassedByMe = 0 AND isSuperLikedByMe = 0 AND isMutualMatch = 0 AND isAccountDisabled = 0 AND (:excludeUserId IS NULL OR id != :excludeUserId)")
  suspend fun getEligibleDeckCount(excludeUserId: String? = null): Int

  @Query("SELECT id FROM dating_profiles WHERE isLikedByMe = 1 OR isSuperLikedByMe = 1")
  suspend fun getLikedProfileIds(): List<String>

  @Query("SELECT id FROM dating_profiles WHERE isPassedByMe = 1")
  suspend fun getPassedProfileIds(): List<String>

  @Query("SELECT id FROM dating_profiles WHERE isMutualMatch = 1")
  suspend fun getMatchedProfileIds(): List<String>

  @Query("SELECT * FROM dating_profiles WHERE isMutualMatch = 1 ORDER BY matchedTimestamp DESC")
  fun getMutualMatches(): Flow<List<ProfileEntity>>

  @Query("SELECT * FROM dating_profiles WHERE isMutualMatch = 1 ORDER BY matchedTimestamp DESC")
  suspend fun getMutualMatchesList(): List<ProfileEntity>

  @Query("DELETE FROM dating_profiles WHERE id LIKE 'profile_%'")
  suspend fun deleteMockProfiles()

  @Query("SELECT * FROM dating_profiles WHERE likedMe = 1 AND isMutualMatch = 0 AND isPassedByMe = 0 AND isLikedByMe = 0 AND isAccountDisabled = 0 ORDER BY id ASC")
  fun getProfilesWhoLikedMe(): Flow<List<ProfileEntity>>

  @Query("UPDATE dating_profiles SET likedMe = 0, isPassedByMe = 1 WHERE id = :id")
  suspend fun passFromLikesYou(id: String)

  @Query("SELECT * FROM dating_profiles WHERE id = :id")
  suspend fun getProfileById(id: String): ProfileEntity?

  @Query("SELECT * FROM dating_profiles WHERE id = :id")
  fun getProfileByIdFlow(id: String): Flow<ProfileEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertProfiles(profiles: List<ProfileEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertProfile(profile: ProfileEntity)

  @Query("DELETE FROM dating_profiles WHERE id = :id")
  suspend fun deleteProfileById(id: String)

  @Query("UPDATE dating_profiles SET isAccountDisabled = :disabled WHERE id = :id")
  suspend fun setProfileDisabledStatus(id: String, disabled: Boolean)

  @Query("DELETE FROM dating_profiles")
  suspend fun deleteAllProfiles()

  @Update
  suspend fun updateProfile(profile: ProfileEntity)

  @Query("UPDATE dating_profiles SET isLikedByMe = 1, isMutualMatch = :isMutual, matchedTimestamp = :matchedTimestamp WHERE id = :id")
  suspend fun markLiked(id: String, isMutual: Boolean, matchedTimestamp: Long?)

  @Query("UPDATE dating_profiles SET likedMe = 1 WHERE id = :id")
  suspend fun markIncomingLike(id: String)

  @Query("UPDATE dating_profiles SET isLikedByMe = 1, isMutualMatch = 1, matchedTimestamp = :matchedTimestamp WHERE id = :id")
  suspend fun markMutualMatch(id: String, matchedTimestamp: Long)

  @Query("UPDATE dating_profiles SET isPassedByMe = 1 WHERE id = :id")
  suspend fun markPassed(id: String)

  @Query("UPDATE dating_profiles SET isSuperLikedByMe = 1, isMutualMatch = 1, matchedTimestamp = :matchedTimestamp WHERE id = :id")
  suspend fun markSuperLiked(id: String, matchedTimestamp: Long)

  @Query("UPDATE dating_profiles SET isLikedByMe = 0, isPassedByMe = 0, isSuperLikedByMe = 0, isMutualMatch = 0, matchedTimestamp = NULL WHERE id = :id")
  suspend fun rewindSwipe(id: String)

  @Query("UPDATE dating_profiles SET isPassedByMe = 0 WHERE isMutualMatch = 0 AND isLikedByMe = 0 AND isSuperLikedByMe = 0")
  suspend fun resetPassedProfiles()

  // Swipes and Tier tracking
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSwipeRecord(record: SwipeRecordEntity)

  @Query("SELECT * FROM swipe_records WHERE profileId = :profileId AND monthKey = :monthKey LIMIT 1")
  suspend fun getSwipeRecordForProfile(profileId: String, monthKey: String): SwipeRecordEntity?

  @Query("SELECT COUNT(*) FROM swipe_records WHERE monthKey = :monthKey")
  fun getMonthlySwipeCountFlow(monthKey: String): Flow<Int>

  @Query("SELECT COUNT(*) FROM swipe_records WHERE monthKey = :monthKey")
  suspend fun getMonthlySwipeCount(monthKey: String): Int

  @Query("SELECT * FROM swipe_records ORDER BY timestamp DESC LIMIT 1")
  suspend fun getLastSwipeRecord(): SwipeRecordEntity?

  @Query("DELETE FROM swipe_records WHERE id = :id")
  suspend fun deleteSwipeRecord(id: Long)

  // User Profile
  @Query("SELECT * FROM user_profile ORDER BY isOnboardingCompleted DESC, id DESC LIMIT 1")
  fun getUserProfileFlow(): Flow<UserProfileEntity?>

  @Query("SELECT * FROM user_profile WHERE phoneNumber = :phone LIMIT 1")
  suspend fun getUserByPhone(phone: String): UserProfileEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveUserProfile(user: UserProfileEntity)

  @Query("DELETE FROM user_profile WHERE id != :currentId")
  suspend fun deleteOtherUserProfiles(currentId: String)

  @Query("UPDATE user_profile SET isAccountDisabled = :disabled")
  suspend fun setAccountDisabled(disabled: Boolean)

  @Query("DELETE FROM user_profile")
  suspend fun deleteUserProfile()

  @Query("DELETE FROM chat_messages")
  suspend fun deleteAllMessages()

  @Query("DELETE FROM swipe_records")
  suspend fun deleteAllSwipeRecords()

  // Chat Messages
  @Query("SELECT * FROM chat_messages WHERE (matchId = :matchId OR conversationId = :conversationId) AND (currentUserId = :currentUserId OR currentUserId = '') ORDER BY timestamp ASC")
  fun getMessagesForConversation(conversationId: String, matchId: String, currentUserId: String): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages WHERE matchId = :matchId AND (currentUserId = :currentUserId OR currentUserId = '') ORDER BY timestamp ASC")
  fun getMessagesForMatch(matchId: String, currentUserId: String = ""): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages WHERE (currentUserId = :currentUserId OR currentUserId = '') ORDER BY timestamp DESC")
  fun getAllMessagesFlow(currentUserId: String = ""): Flow<List<ChatMessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertMessage(message: ChatMessageEntity)

  @Query("SELECT * FROM chat_messages WHERE matchId = :matchId AND (currentUserId = :currentUserId OR currentUserId = '') ORDER BY timestamp DESC LIMIT 1")
  suspend fun getLatestMessage(matchId: String, currentUserId: String = ""): ChatMessageEntity?

  @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
  suspend fun getMessageById(id: String): ChatMessageEntity?

  @Query("UPDATE chat_messages SET isRead = 1 WHERE matchId = :matchId AND isFromMe = 0 AND (currentUserId = :currentUserId OR currentUserId = '')")
  suspend fun markMessagesAsRead(matchId: String, currentUserId: String = "")

  @Query("DELETE FROM chat_messages WHERE matchId = :matchId AND (currentUserId = :currentUserId OR currentUserId = '')")
  suspend fun deleteMessagesForMatch(matchId: String, currentUserId: String = "")

  @Query("DELETE FROM chat_messages WHERE currentUserId = :currentUserId")
  suspend fun deleteMessagesForUser(currentUserId: String)

  @Query("UPDATE dating_profiles SET isMutualMatch = 0, isLikedByMe = 0, isSuperLikedByMe = 0, matchedTimestamp = NULL WHERE id = :matchId")
  suspend fun unmatchProfile(matchId: String)

  // Subscription
  @Query("SELECT * FROM subscription_info WHERE id = 'current_sub' LIMIT 1")
  fun getSubscriptionFlow(): Flow<SubscriptionEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveSubscription(subscription: SubscriptionEntity)

  @Query("DELETE FROM subscription_info")
  suspend fun deleteSubscription()

  @Query("SELECT COUNT(*) FROM dating_profiles")
  suspend fun getProfilesCount(): Int

  // App Notifications
  @Query("SELECT * FROM app_notifications WHERE userId = :userId OR userId = '' ORDER BY timestamp DESC")
  fun getNotificationsFlow(userId: String): Flow<List<AppNotificationEntity>>

  @Query("SELECT COUNT(*) FROM app_notifications WHERE (userId = :userId OR userId = '') AND isRead = 0")
  fun getUnreadNotificationsCountFlow(userId: String): Flow<Int>

  @Query("SELECT * FROM app_notifications WHERE id = :id LIMIT 1")
  suspend fun getNotificationById(id: String): AppNotificationEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNotification(notification: AppNotificationEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertNotifications(notifications: List<AppNotificationEntity>)

  @Query("UPDATE app_notifications SET isRead = 1 WHERE id = :id")
  suspend fun markNotificationAsRead(id: String)

  @Query("UPDATE app_notifications SET isRead = 1 WHERE userId = :userId OR userId = ''")
  suspend fun markAllNotificationsAsRead(userId: String)

  @Query("DELETE FROM app_notifications WHERE id = :id")
  suspend fun deleteNotification(id: String)

  @Query("DELETE FROM app_notifications WHERE userId = :userId OR userId = ''")
  suspend fun deleteAllNotifications(userId: String)

  @Query("DELETE FROM payment_transactions")
  suspend fun clearPaymentHistory()

  // Payment Transactions
  @Query("SELECT * FROM payment_transactions ORDER BY timestamp DESC")
  fun getAllPaymentTransactionsFlow(): Flow<List<PaymentTransactionEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPaymentTransaction(transaction: PaymentTransactionEntity)

  @Query("SELECT * FROM payment_transactions WHERE transactionId = :id LIMIT 1")
  suspend fun getPaymentTransactionById(id: String): PaymentTransactionEntity?
}
