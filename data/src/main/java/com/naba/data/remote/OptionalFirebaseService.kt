package com.naba.data.remote

import android.content.Context
import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.naba.domain.model.StoreAppItem
import com.naba.domain.model.StoreCategory
import com.naba.domain.model.StoreUser
import com.naba.domain.model.UserRole
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Optional, crash-safe Firebase integration wrapper.
 * ALWAYS verifies FirebaseApp.getApps(context).isNotEmpty() before touching Firebase APIs,
 * and reads default_web_client_id dynamically via resources.getIdentifier(...) so the project
 * builds and runs cleanly even when google-services.json is absent.
 */
class OptionalFirebaseService(private val context: Context) {

  fun isFirebaseAvailable(): Boolean = runCatching {
    FirebaseApp.getApps(context).isNotEmpty()
  }.getOrDefault(false)

  fun getGoogleWebClientId(): String? {
    val resId = context.resources.getIdentifier(
      "default_web_client_id",
      "string",
      context.packageName
    )
    if (resId == 0) return null
    val value = runCatching { context.getString(resId) }.getOrNull()
    return value?.takeIf { it.isNotBlank() && !it.startsWith("REPLACE") }
  }

  fun currentCloudUser(): StoreUser? {
    if (!isFirebaseAvailable()) return null
    val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return null
    return StoreUser(
      uid = user.uid,
      displayName = user.displayName ?: user.email?.substringBefore("@") ?: "Naba User",
      email = user.email.orEmpty(),
      role = UserRole.USER,
      isCloudAuthenticated = true
    )
  }

  suspend fun signInWithEmail(email: String, password: String): Result<StoreUser> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Firebase not configured (Local Mode active)"))
    }
    return suspendCancellableCoroutine { cont ->
      FirebaseAuth.getInstance().signInWithEmailAndPassword(email, password)
        .addOnSuccessListener { authRes ->
          val u = authRes.user
          if (u != null) {
            cont.resume(
              Result.success(
                StoreUser(
                  uid = u.uid,
                  displayName = u.displayName ?: email.substringBefore("@"),
                  email = u.email ?: email,
                  role = UserRole.USER,
                  isCloudAuthenticated = true
                )
              )
            )
          } else {
            cont.resume(Result.failure(IllegalStateException("Empty Firebase user")))
          }
        }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }

  suspend fun signUpWithEmail(displayName: String, email: String, password: String): Result<StoreUser> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Firebase not configured (Local Mode active)"))
    }
    return suspendCancellableCoroutine { cont ->
      FirebaseAuth.getInstance().createUserWithEmailAndPassword(email, password)
        .addOnSuccessListener { authRes ->
          val u = authRes.user
          if (u != null) {
            val profile = UserProfileChangeRequest.Builder().setDisplayName(displayName).build()
            u.updateProfile(profile)
            cont.resume(
              Result.success(
                StoreUser(
                  uid = u.uid,
                  displayName = displayName,
                  email = u.email ?: email,
                  role = UserRole.USER,
                  isCloudAuthenticated = true
                )
              )
            )
          } else {
            cont.resume(Result.failure(IllegalStateException("Empty Firebase user")))
          }
        }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }

  suspend fun signInWithGoogleIdToken(idToken: String): Result<StoreUser> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Firebase not configured (Local Mode active)"))
    }
    val cred = GoogleAuthProvider.getCredential(idToken, null)
    return suspendCancellableCoroutine { cont ->
      FirebaseAuth.getInstance().signInWithCredential(cred)
        .addOnSuccessListener { authRes ->
          val u = authRes.user
          if (u != null) {
            cont.resume(
              Result.success(
                StoreUser(
                  uid = u.uid,
                  displayName = u.displayName ?: "Google User",
                  email = u.email.orEmpty(),
                  role = UserRole.USER,
                  isCloudAuthenticated = true
                )
              )
            )
          } else {
            cont.resume(Result.failure(IllegalStateException("Google Sign-In returned empty user")))
          }
        }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }

  fun signOut() {
    if (!isFirebaseAvailable()) return
    runCatching { FirebaseAuth.getInstance().signOut() }
  }

  suspend fun pushStoreAppToCloud(item: StoreAppItem): Result<Unit> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Local Mode active"))
    }
    val map = hashMapOf(
      "id" to item.id,
      "name" to item.name,
      "packageName" to item.packageName,
      "developerName" to item.developerName,
      "versionName" to item.versionName,
      "versionCode" to item.versionCode,
      "sizeBytes" to item.sizeBytes,
      "category" to item.category.name,
      "isCustomized" to item.isCustomized,
      "description" to item.description,
      "changelog" to item.changelog,
      "downloadCount" to item.downloadCount,
      "rating" to item.rating.toDouble(),
      "updatedAt" to item.updatedAt
    )
    return suspendCancellableCoroutine { cont ->
      FirebaseFirestore.getInstance()
        .collection("naba_store_apps")
        .document(item.id)
        .set(map)
        .addOnSuccessListener { cont.resume(Result.success(Unit)) }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }

  suspend fun uploadApkToStorage(appId: String, localUri: Uri): Result<String> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Local Mode active"))
    }
    return suspendCancellableCoroutine { cont ->
      val ref = FirebaseStorage.getInstance().reference.child("store_apks/$appId.apk")
      ref.putFile(localUri)
        .continueWithTask { task ->
          if (!task.isSuccessful) throw task.exception ?: IllegalStateException("Upload failed")
          ref.downloadUrl
        }
        .addOnSuccessListener { url -> cont.resume(Result.success(url.toString())) }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }

  suspend fun fetchStoreAppsFromCloud(): Result<List<StoreAppItem>> {
    if (!isFirebaseAvailable()) {
      return Result.failure(IllegalStateException("Local Mode active"))
    }
    return suspendCancellableCoroutine { cont ->
      FirebaseFirestore.getInstance()
        .collection("naba_store_apps")
        .get()
        .addOnSuccessListener { snapshot ->
          val items = snapshot.documents.mapNotNull { doc ->
            val id = doc.getString("id") ?: doc.id
            val name = doc.getString("name") ?: return@mapNotNull null
            val catName = doc.getString("category") ?: StoreCategory.APPS.name
            val cat = StoreCategory.entries.firstOrNull { it.name == catName } ?: StoreCategory.APPS
            StoreAppItem(
              id = id,
              name = name,
              packageName = doc.getString("packageName") ?: "com.naba.store.$id",
              developerName = doc.getString("developerName") ?: "NABA Publisher",
              versionName = doc.getString("versionName") ?: "1.0.0",
              versionCode = doc.getLong("versionCode") ?: 1L,
              sizeBytes = doc.getLong("sizeBytes") ?: 0L,
              category = cat,
              isCustomized = doc.getBoolean("isCustomized") ?: false,
              description = doc.getString("description").orEmpty(),
              changelog = doc.getString("changelog").orEmpty(),
              downloadCount = (doc.getLong("downloadCount") ?: 0L).toInt(),
              rating = (doc.getDouble("rating") ?: 4.8).toFloat(),
              apkLocalPath = null,
              iconPath = null,
              screenshotPaths = emptyList(),
              updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
            )
          }
          cont.resume(Result.success(items))
        }
        .addOnFailureListener { cont.resume(Result.failure(it)) }
    }
  }
}
