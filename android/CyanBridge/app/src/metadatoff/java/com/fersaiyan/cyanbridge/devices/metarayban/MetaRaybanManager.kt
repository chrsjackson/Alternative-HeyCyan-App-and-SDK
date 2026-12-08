package com.fersaiyan.cyanbridge.devices.metarayban

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.fersaiyan.cyanbridge.shared.glasses.MetaRegistrationPath
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * No-Meta build of [MetaRaybanManager], compiled when the app is built without the Meta
 * Wearables DAT SDK (no GitHub Packages token). It has the same public API as the real manager
 * in src/metadat/java, so the rest of the app compiles unchanged, and every Meta action reports
 * [MetaDatBuild.NOT_INCLUDED_MESSAGE] instead of reaching the glasses.
 *
 * Keep the public members and nested types in step with src/metadat/java's MetaRaybanManager.
 */
class MetaRaybanManager private constructor(context: Context) {

    companion object {
        private const val TAG = "MetaRaybanManager"
        private val META_AI_PACKAGES = listOf("com.facebook.stella", "com.facebook.stella_debug")

        @Volatile
        private var instance: MetaRaybanManager? = null

        fun getInstance(context: Context): MetaRaybanManager {
            return instance ?: synchronized(this) {
                instance ?: MetaRaybanManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val context = context.applicationContext

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _registrationState = MutableStateFlow(RegistrationState.UNAVAILABLE)
    val registrationState: StateFlow<RegistrationState> = _registrationState.asStateFlow()

    private val _metaAccessState = MutableStateFlow(MetaAccessState.FAILED)
    val metaAccessState: StateFlow<MetaAccessState> = _metaAccessState.asStateFlow()

    val appIdConfigured: Boolean = false

    private val _registrationPath = MutableStateFlow(MetaRegistrationPath.UNKNOWN)
    val registrationPath: StateFlow<MetaRegistrationPath> = _registrationPath.asStateFlow()

    private val _availableDeviceCount = MutableStateFlow(0)
    val availableDeviceCount: StateFlow<Int> = _availableDeviceCount.asStateFlow()

    private val _selectedDeviceName = MutableStateFlow<String?>(null)
    val selectedDeviceName: StateFlow<String?> = _selectedDeviceName.asStateFlow()

    /** The real manager exposes DAT's LinkState here; callers only observe changes, and it never changes here. */
    private val _selectedDeviceLinkState = MutableStateFlow<Any?>(null)
    val selectedDeviceLinkState: StateFlow<Any?> = _selectedDeviceLinkState.asStateFlow()

    private val _cameraPermissionGranted = MutableStateFlow(false)
    val cameraPermissionGranted: StateFlow<Boolean> = _cameraPermissionGranted.asStateFlow()

    private val _selectedDeviceIsDisplayCapable = MutableStateFlow(false)
    val selectedDeviceIsDisplayCapable: StateFlow<Boolean> = _selectedDeviceIsDisplayCapable.asStateFlow()

    private val _deviceSessionState = MutableStateFlow(DeviceSessionState.IDLE)
    val deviceSessionState: StateFlow<DeviceSessionState> = _deviceSessionState.asStateFlow()

    private val _streamState = MutableStateFlow(StreamState.STOPPED)
    val streamState: StateFlow<StreamState> = _streamState.asStateFlow()

    private val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    private val _lastCapturedPhoto = MutableStateFlow<CapturedPhoto?>(null)
    val lastCapturedPhoto: StateFlow<CapturedPhoto?> = _lastCapturedPhoto.asStateFlow()

    private val _isDisplayActive = MutableStateFlow(false)
    val isDisplayActive: StateFlow<Boolean> = _isDisplayActive.asStateFlow()

    // Set from the start so any Meta screen explains why nothing works.
    private val _lastError = MutableStateFlow<String?>("metaDat: ${MetaDatBuild.NOT_INCLUDED_MESSAGE}")
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _debugMockEnabled = MutableStateFlow(false)
    val debugMockEnabled: StateFlow<Boolean> = _debugMockEnabled.asStateFlow()

    fun isDebugMockEnabled(): Boolean = false

    /** The debug mock simulates DAT, which this build doesn't have; the request is ignored. */
    fun setDebugMockEnabled(enabled: Boolean) {
        if (enabled) notIncluded("debugMock")
    }

    /** Never initializes: reports that Meta isn't in this build so setup screens can say so. */
    fun initialize() {
        notIncluded("initialize")
    }

    fun startRegistration(activity: Activity) {
        notIncluded("startRegistration")
    }

    fun startUnregistration(activity: Activity) {
        notIncluded("startUnregistration")
    }

    fun onSetupChoiceChanged() = Unit

    fun isRegistered(): Boolean = false

    fun isCameraReady(): Boolean = false

    suspend fun awaitCameraReady(timeoutMs: Long = 10_000L): Boolean = false

    fun refreshRegistrationState() {
        notIncluded("refreshRegistrationState")
    }

    fun handleRegistrationCallback(intent: Intent): Boolean {
        if (!intent.data?.scheme.equals("cyanbridge", ignoreCase = true)) return false
        notIncluded("registrationCallback")
        return true
    }

    fun checkCameraPermission(
        onGranted: () -> Unit,
        onRequestNeeded: () -> Unit,
        onError: (String) -> Unit,
    ) {
        onError(notIncluded("cameraPermission"))
    }

    fun recordCameraPermissionResult(granted: Boolean) {
        _cameraPermissionGranted.value = false
    }

    fun startSession(onSuccess: () -> Unit, onError: (String) -> Unit) {
        onError(notIncluded("startSession"))
    }

    fun stopSession() = Unit

    fun startStreaming(
        onFrame: (Bitmap) -> Unit,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        onError(notIncluded("startStreaming"))
    }

    fun stopStreaming() = Unit

    fun capturePhoto(onSuccess: (CapturedPhoto) -> Unit, onError: (String) -> Unit) {
        onError(notIncluded("capturePhoto"))
    }

    suspend fun capturePhotoOnce(timeoutMs: Long = 20_000L): CapturedPhoto =
        throw IllegalStateException(notIncluded("capturePhotoOnce"))

    suspend fun savePhotoForProcessing(photo: CapturedPhoto, namePrefix: String): File =
        throw IllegalStateException(notIncluded("savePhotoForProcessing"))

    fun startDisplay(onSuccess: () -> Unit, onError: (String) -> Unit) {
        onError(notIncluded("startDisplay"))
    }

    fun stopDisplay() = Unit

    fun reportExternalError(operation: String, message: String): String {
        val detail = "$operation: ${message.ifBlank { "Unknown error" }}"
        _lastError.value = detail
        Log.w(TAG, detail)
        return detail
    }

    fun diagnosticsSnapshot(): String = buildString {
        appendLine("Meta Wearables DAT: not included in this build")
        appendLine("metaAiInstalled=${isMetaAiInstalled()}")
        append("lastError=${_lastError.value}")
    }

    fun registrationGuidance(): String? = MetaDatBuild.NOT_INCLUDED_MESSAGE

    fun installedMetaAiPackageName(): String? = META_AI_PACKAGES.firstOrNull { packageName ->
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess
    }

    fun isMetaAiInstalled(): Boolean = installedMetaAiPackageName() != null

    fun metaGlassesBondedToPhone(): Boolean? = null

    fun destroy() {
        instance = null
    }

    private fun notIncluded(operation: String): String {
        _isInitialized.value = false
        _metaAccessState.value = MetaAccessState.FAILED
        return reportExternalError(operation, MetaDatBuild.NOT_INCLUDED_MESSAGE)
    }

    // Nested types: identical to the real manager's, since shared code and tests use them.

    data class CapturedPhoto(
        val bytes: ByteArray,
        val mimeType: String,
        val uri: Uri?,
    )

    enum class RegistrationState {
        UNAVAILABLE,
        AVAILABLE,
        REGISTERED,
        REGISTERING,
        UNREGISTERING,
    }

    enum class DeviceSessionState {
        IDLE,
        STARTING,
        STARTED,
        PAUSED,
        STOPPING,
        STOPPED,
    }

    enum class StreamState {
        STOPPED,
        STARTING,
        STARTED,
        STREAMING,
        STOPPING,
        PAUSED,
        CLOSED,
    }
}
