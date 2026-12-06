package com.example.firebase

import android.content.Context
import com.example.R
import com.example.model.DiagnosticReport
import com.example.model.MouseInputMode
import com.example.model.VmConfig
import com.example.model.VmStatus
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

/**
 * Authenticated Firestore Cloud Sync repository.
 * Always initializes Firestore with `R.string.firestore_database_id` (NEVER `(default)`).
 * Mirrors `firestore.rules` 1:1 with fail-fast `requireUserId()`, `Result<Unit>` mutations,
 * `FieldValue.serverTimestamp()`, and `ServerTimestampBehavior.ESTIMATE`.
 */
class FirestoreCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<CloudUserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            CloudUserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.GET, path)
                    }
                    throw error
                },
        )
    }

    fun observeVmProfiles(userId: String): Flow<List<CloudVmProfile>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/vm_profiles"
        emitAll(
            db.collection("users").document(userId).collection("vm_profiles")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudVmProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    fun observeCrashReports(userId: String): Flow<List<CloudCrashReport>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/crash_reports"
        emitAll(
            db.collection("users").document(userId).collection("crash_reports")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudCrashReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun ensureUserProfile(
        displayName: String,
        darkMode: Boolean,
        mouseInputMode: MouseInputMode,
        qemuFirmwareInstalled: Boolean,
        qemuFirmwareVersion: String,
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "WinDroid User" }.take(80)
            val safeFwVer = qemuFirmwareVersion.trim().take(60)
            if (!snapshot.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "darkMode" to darkMode,
                    "mouseInputMode" to mouseInputMode.name,
                    "qemuFirmwareInstalled" to qemuFirmwareInstalled,
                    "qemuFirmwareVersion" to safeFwVer,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "darkMode" to darkMode,
                        "mouseInputMode" to mouseInputMode.name,
                        "qemuFirmwareInstalled" to qemuFirmwareInstalled,
                        "qemuFirmwareVersion" to safeFwVer,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFirmwareStatus(installed: Boolean, version: String): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            val safeVersion = version.trim().take(60)
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "qemuFirmwareInstalled" to installed,
                        "qemuFirmwareVersion" to safeVersion,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                val userName = auth.currentUser?.displayName?.trim()?.ifBlank { "WinDroid User" } ?: "WinDroid User"
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to userName.take(80),
                        "darkMode" to true,
                        "mouseInputMode" to MouseInputMode.TOUCHPAD.name,
                        "qemuFirmwareInstalled" to installed,
                        "qemuFirmwareVersion" to safeVersion,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncVmProfile(config: VmConfig): Result<Unit> {
        var docPath = "users/unauthenticated/vm_profiles"
        return try {
            val uid = requireUserId()
            val profileId = "vm_${config.id.coerceAtLeast(1L)}"
            val docRef = db.collection("users").document(uid)
                .collection("vm_profiles").document(profileId)
            docPath = docRef.path

            val safeName = config.name.trim().ifBlank { "Windows 11 Lite x64" }.take(80)
            val safeDiskFormat = if (config.diskFormat.equals("raw", ignoreCase = true)) "raw" else "qcow2"
            val isoName = config.isoDisplayName?.trim()?.take(180)?.takeIf { it.isNotEmpty() }

            val existing = docRef.get().await()
            if (existing.exists()) {
                val updateMap = mutableMapOf<String, Any>(
                    "name" to safeName,
                    "cpuCores" to config.cpuCores.coerceIn(1, 16),
                    "ramMb" to config.ramMb.coerceIn(512, 8192),
                    "diskSizeGb" to config.diskSizeGb.coerceIn(4, 256),
                    "diskFormat" to safeDiskFormat,
                    "bootDevice" to config.bootDevice.name,
                    "firmware" to config.firmware.name,
                    "resolution" to config.resolution.name,
                    "graphics" to config.graphics.name,
                    "audioAdapter" to config.audioAdapter.name,
                    "networkAdapter" to config.networkAdapter.name,
                    "isoSizeBytes" to config.isoSizeBytes.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (isoName != null) {
                    updateMap["isoDisplayName"] = isoName
                }
                docRef.update(updateMap).await()
            } else {
                val createMap = mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "cpuCores" to config.cpuCores.coerceIn(1, 16),
                    "ramMb" to config.ramMb.coerceIn(512, 8192),
                    "diskSizeGb" to config.diskSizeGb.coerceIn(4, 256),
                    "diskFormat" to safeDiskFormat,
                    "bootDevice" to config.bootDevice.name,
                    "firmware" to config.firmware.name,
                    "resolution" to config.resolution.name,
                    "graphics" to config.graphics.name,
                    "audioAdapter" to config.audioAdapter.name,
                    "networkAdapter" to config.networkAdapter.name,
                    "isoDisplayName" to isoName,
                    "isoSizeBytes" to config.isoSizeBytes.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun uploadCrashReport(report: DiagnosticReport): Result<Unit> {
        var docPath = "users/unauthenticated/crash_reports"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("crash_reports").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to report.title.trim().ifBlank { "Diagnostic Report" }.take(140),
                "errorMessage" to report.errorMessage.trim().ifBlank { "Unknown error" }.take(2000),
                "exceptionType" to report.exceptionType.trim().ifBlank { "Exception" }.take(160),
                "appVersion" to report.appVersion.trim().ifBlank { "1.0.0" }.take(40),
                "androidVersion" to report.androidVersion.trim().ifBlank { "Android" }.take(60),
                "deviceModel" to report.deviceModel.trim().ifBlank { "Android Device" }.take(100),
                "vmConfigSummary" to report.vmConfigSummary.trim().ifBlank { "Default VM" }.take(600),
                "qemuLogs" to report.qemuLogs.take(4000),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun uploadVmActivity(title: String, detail: String, status: VmStatus): Result<Unit> {
        var docPath = "users/unauthenticated/vm_activity"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("vm_activity").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to title.trim().ifBlank { "VM Event" }.take(120),
                "detail" to detail.trim().take(400),
                "status" to status.name,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
