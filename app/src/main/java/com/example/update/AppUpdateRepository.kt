package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.R
import com.example.data.remote.OperationType
import com.example.data.remote.awaitResult
import com.example.data.remote.handleFirestoreError
import com.example.data.remote.userFriendlyFirestoreMessage
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

interface AppUpdateSource {
    val currentVersionCode: Int
    val currentVersionName: String

    suspend fun checkLatestRelease(): UpdateCheckResult

    suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File>

    fun canInstallPackages(): Boolean

    fun buildUnknownSourcesSettingsIntent(): Intent

    fun buildInstallApkIntent(apkFile: File): Intent

    fun buildBrowserIntent(url: String): Intent? = null

    fun cleanupCachedUpdates()
}

internal sealed interface ParsedReleaseConfig {
    data class Valid(val release: AppReleaseInfo) : ParsedReleaseConfig
    data class Invalid(val reason: String) : ParsedReleaseConfig
}

class FirebaseAppUpdateRepository(
    context: Context,
    override val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    override val currentVersionName: String = BuildConfig.VERSION_NAME
) : AppUpdateSource {

    private val appContext = context.applicationContext
    private val auth: FirebaseAuth by lazy { Firebase.auth }
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val updatesCacheDir: File
        get() = File(appContext.cacheDir, APK_UPDATES_DIR_NAME)

    override suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            return@withContext UpdateCheckResult.Error(
                "Please sign in with Google before checking for updates."
            )
        }

        try {
            val docRef = db.collection(APP_CONFIG_COLLECTION).document(LATEST_RELEASE_DOC_ID)
            val snapshot = try {
                docRef.get(Source.SERVER).awaitResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
                ) {
                    docRef.get(Source.DEFAULT).awaitResult()
                } else {
                    throw e
                }
            }

            if (!snapshot.exists()) {
                return@withContext UpdateCheckResult.NotConfigured(
                    reason = "Document \"$APP_CONFIG_COLLECTION/$LATEST_RELEASE_DOC_ID\" does not exist yet in this Firestore database.",
                    documentMissing = true
                )
            }

            when (val parsed = parseReleaseFields(snapshot.data.orEmpty(), currentVersionCode, currentVersionName)) {
                is ParsedReleaseConfig.Invalid -> {
                    UpdateCheckResult.NotConfigured(
                        reason = parsed.reason,
                        documentMissing = false
                    )
                }
                is ParsedReleaseConfig.Valid -> {
                    val isNewer = parsed.release.isNewerThan(currentVersionCode) ||
                        compareVersionNames(parsed.release.latestVersionName, currentVersionName) > 0
                    if (isNewer) {
                        UpdateCheckResult.UpdateAvailable(parsed.release)
                    } else {
                        UpdateCheckResult.UpToDate(parsed.release)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                exception = e,
                operationType = OperationType.GET,
                path = "$APP_CONFIG_COLLECTION/$LATEST_RELEASE_DOC_ID",
                auth = auth
            )
            val code = (e as? FirebaseFirestoreException)?.code?.name ?: "ERROR"
            val baseMsg = userFriendlyFirestoreMessage(e)
            UpdateCheckResult.Error(
                "$baseMsg [$code on $APP_CONFIG_COLLECTION/$LATEST_RELEASE_DOC_ID]"
            )
        }
    }

    override suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val originalUrl = release.apkUrl.trim()
        if (!isValidHttpsApkUrl(originalUrl)) {
            return@withContext Result.failure(
                UpdateDownloadException(
                    message = "Release APK URL must use a valid HTTPS link.",
                    fallbackBrowserUrl = null
                )
            )
        }
        val resolvedUrl = resolveDirectDownloadUrl(originalUrl)

        cleanupCachedUpdates()
        val dir = updatesCacheDir
        if (!dir.exists() && !dir.mkdirs()) {
            return@withContext Result.failure(
                IOException("Could not create temporary download directory.")
            )
        }

        val tempFile = File(dir, "exampulse_v${release.latestVersionCode}.apk.tmp")
        val finalFile = File(dir, "exampulse_v${release.latestVersionCode}.apk")
        var activeUrl = resolvedUrl
        var driveRetryAttempted = false

        try {
            for (attempt in 0..1) {
                val request = Request.Builder()
                    .url(activeUrl)
                    .header("User-Agent", "ExamPulseAI-Android/$currentVersionName")
                    .get()
                    .build()
                val call = httpClient.newCall(request)
                val retryNextUrl: String? = try {
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            return@withContext Result.failure(
                                UpdateDownloadException(
                                    message = "Download failed with server status ${response.code}. You can open the link in your browser instead.",
                                    fallbackBrowserUrl = originalUrl
                                )
                            )
                        }

                        val body = response.body ?: return@withContext Result.failure(
                            UpdateDownloadException(
                                message = "Update server returned an empty download response.",
                                fallbackBrowserUrl = originalUrl
                            )
                        )

                        val contentType = response.header("Content-Type").orEmpty().lowercase()
                        if (contentType.contains("text/html")) {
                            val responseHost = response.request.url.host.lowercase()
                            if (!driveRetryAttempted && isGoogleDriveHost(responseHost)) {
                                val htmlSnippet = readSnippetUtf8(body.byteStream(), maxBytes = 65_536)
                                val confirmUrl = extractGoogleDriveConfirmUrl(htmlSnippet, originalUrl)
                                if (confirmUrl != null) {
                                    driveRetryAttempted = true
                                    return@use confirmUrl
                                }
                            }
                            return@withContext Result.failure(
                                UpdateDownloadException(
                                    message = "This link returned a web page instead of an APK file. Use a direct .apk download URL (or set Drive sharing to 'Anyone with the link') or open it in your browser.",
                                    fallbackBrowserUrl = originalUrl
                                )
                            )
                        }

                        val headerTotalBytes = body.contentLength()
                        val expectedTotal = when {
                            headerTotalBytes > 0L -> headerTotalBytes
                            release.fileSizeBytes > 0L -> release.fileSizeBytes
                            else -> -1L
                        }

                        val digest = MessageDigest.getInstance("SHA-256")
                        var downloaded = 0L
                        val headerBytes = ByteArray(2)
                        var headerBytesRead = 0
                        val buffer = ByteArray(8192)
                        var lastProgressEmitMs = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(tempFile).use { output ->
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    if (read > 0) {
                                        if (headerBytesRead < 2) {
                                            val toCopy = minOf(2 - headerBytesRead, read)
                                            System.arraycopy(buffer, 0, headerBytes, headerBytesRead, toCopy)
                                            headerBytesRead += toCopy
                                        }
                                        output.write(buffer, 0, read)
                                        digest.update(buffer, 0, read)
                                        downloaded += read
                                        val now = System.currentTimeMillis()
                                        if (now - lastProgressEmitMs >= 100L) {
                                            lastProgressEmitMs = now
                                            onProgress(downloaded, expectedTotal)
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }

                        onProgress(downloaded, expectedTotal.coerceAtLeast(downloaded))

                        if (downloaded <= 0L || headerBytesRead < 2 || headerBytes[0] != 0x50.toByte() || headerBytes[1] != 0x4B.toByte()) {
                            tempFile.delete()
                            return@withContext Result.failure(
                                UpdateDownloadException(
                                    message = "Downloaded file is not a valid Android APK package (it may be a share or sign-in page). Try opening the link in your browser.",
                                    fallbackBrowserUrl = originalUrl
                                )
                            )
                        }

                        val expectedSha = normalizeSha256(release.sha256)
                        if (expectedSha.isNotBlank()) {
                            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                            if (actualSha != expectedSha) {
                                tempFile.delete()
                                return@withContext Result.failure(
                                    SecurityException("Downloaded APK failed SHA-256 integrity verification.")
                                )
                            }
                        }

                        if (finalFile.exists()) {
                            finalFile.delete()
                        }
                        if (!tempFile.renameTo(finalFile)) {
                            tempFile.copyTo(finalFile, overwrite = true)
                            tempFile.delete()
                        }

                        return@withContext Result.success(finalFile)
                    }
                } catch (e: CancellationException) {
                    call.cancel()
                    tempFile.delete()
                    throw e
                }

                if (retryNextUrl == null || attempt == 1) {
                    break
                }
                activeUrl = retryNextUrl
            }
            Result.failure(
                UpdateDownloadException(
                    message = "Could not resolve a direct APK download URL.",
                    fallbackBrowserUrl = originalUrl
                )
            )
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure<File>(
                if (e is UpdateDownloadException) e
                else UpdateDownloadException(
                    message = e.localizedMessage ?: "Failed to download the update APK.",
                    fallbackBrowserUrl = originalUrl,
                    cause = e
                )
            )
        }
    }

    override fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    override fun buildUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        )
    }

    override fun buildInstallApkIntent(apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun buildBrowserIntent(url: String): Intent? {
        if (!isValidHttpsApkUrl(url)) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun cleanupCachedUpdates() {
        runCatching {
            val dir = updatesCacheDir
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    file.delete()
                }
            }
        }
    }

    companion object {
        const val APP_CONFIG_COLLECTION = "app_config"
        const val LATEST_RELEASE_DOC_ID = "latest_release"
        const val APK_UPDATES_DIR_NAME = "apk_updates"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val DEFAULT_RELEASE_APK_URL =
            "https://drive.google.com/file/d/1l-GUsjt0cLAFzW7xEvh58_v2yy0Ce8Z9/view?usp=drivesdk"

        private val GOOGLE_DRIVE_FILE_ID_REGEX = Regex("/file/d/([a-zA-Z0-9_-]{10,})")
        private val QUERY_ID_REGEX = Regex("[?&]id=([a-zA-Z0-9_-]{10,})")
        private val DRIVE_UUID_INPUT_REGEX = Regex("""name=["']uuid["']\s+value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val DRIVE_CONFIRM_INPUT_REGEX = Regex("""name=["']confirm["']\s+value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val DRIVE_ID_INPUT_REGEX = Regex("""name=["']id["']\s+value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val VERSION_PART_REGEX = Regex("""\d+""")

        internal fun isValidHttpsApkUrl(url: String): Boolean {
            if (url.isBlank()) return false
            val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
            return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }

        internal fun isGoogleDriveHost(host: String): Boolean {
            val h = host.lowercase()
            return h == "drive.google.com" || h == "docs.google.com" || h == "drive.usercontent.google.com"
        }

        internal fun extractGoogleDriveConfirmUrl(html: String, originalUrl: String): String? {
            if (html.isBlank()) return null
            val uuid = DRIVE_UUID_INPUT_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: return null
            val id = DRIVE_ID_INPUT_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: GOOGLE_DRIVE_FILE_ID_REGEX.find(originalUrl)?.groupValues?.getOrNull(1)
                ?: QUERY_ID_REGEX.find(originalUrl)?.groupValues?.getOrNull(1)
                ?: return null
            val confirm = DRIVE_CONFIRM_INPUT_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
                ?: "t"
            return "https://drive.usercontent.google.com/download?id=${Uri.encode(id)}&export=download&confirm=${Uri.encode(confirm)}&uuid=${Uri.encode(uuid)}"
        }

        internal fun normalizeSha256(raw: String): String {
            return raw.trim()
                .lowercase()
                .removePrefix("sha256:")
                .replace(":", "")
                .replace("-", "")
                .replace(" ", "")
        }

        internal fun compareVersionNames(candidate: String, installed: String): Int {
            val cParts = VERSION_PART_REGEX.findAll(candidate).mapNotNull { it.value.toIntOrNull() }.toList()
            val iParts = VERSION_PART_REGEX.findAll(installed).mapNotNull { it.value.toIntOrNull() }.toList()
            if (cParts.isEmpty() || iParts.isEmpty()) return 0
            val maxLen = maxOf(cParts.size, iParts.size)
            for (idx in 0 until maxLen) {
                val c = cParts.getOrElse(idx) { 0 }
                val i = iParts.getOrElse(idx) { 0 }
                if (c != i) return c.compareTo(i)
            }
            return 0
        }

        internal fun resolveDirectDownloadUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
            if (!uri.scheme.equals("https", ignoreCase = true)) return trimmed
            val host = uri.host?.lowercase().orEmpty()

            // Google Drive sharing link -> direct usercontent download link
            if (host == "drive.google.com" || host == "docs.google.com") {
                val idFromPath = GOOGLE_DRIVE_FILE_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                val idFromQuery = uri.getQueryParameter("id")?.takeIf { it.length >= 10 }
                    ?: QUERY_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                val fileId = idFromPath ?: idFromQuery
                if (!fileId.isNullOrBlank()) {
                    return "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
                }
            }

            // Dropbox sharing link -> dl=1 direct download
            if (host == "www.dropbox.com" || host == "dropbox.com") {
                val builder = uri.buildUpon().clearQuery()
                var hasDl = false
                for (name in uri.queryParameterNames) {
                    if (name == "dl") {
                        builder.appendQueryParameter("dl", "1")
                        hasDl = true
                    } else {
                        uri.getQueryParameters(name).forEach { value ->
                            builder.appendQueryParameter(name, value)
                        }
                    }
                }
                if (!hasDl) {
                    builder.appendQueryParameter("dl", "1")
                }
                return builder.build().toString()
            }

            return trimmed
        }

        internal fun parseReleaseFields(
            fields: Map<String, Any?>,
            currentVersionCode: Int = 1,
            currentVersionName: String = "1.0"
        ): ParsedReleaseConfig {
            if (fields.isEmpty()) {
                return ParsedReleaseConfig.Invalid(
                    "Document \"$APP_CONFIG_COLLECTION/$LATEST_RELEASE_DOC_ID\" exists but has no fields."
                )
            }

            val normalized = LinkedHashMap<String, Any?>(fields.size)
            for ((k, v) in fields) {
                normalized[k.trim().lowercase()] = v
            }

            val rawUrl = firstNonBlankStringCI(
                normalized,
                listOf("apkurl", "apk_url", "downloadurl", "download_url", "downloadlink", "download_link", "url", "link")
            )
            val rawCode = firstNonNullValueCI(
                normalized,
                listOf("latestversioncode", "latest_version_code", "versioncode", "version_code", "buildnumber", "build_number", "build")
            )
            val rawVersionName = firstNonBlankStringCI(
                normalized,
                listOf("latestversionname", "latest_version_name", "versionname", "version_name", "version")
            )

            val parsedCode = parsePositiveInt(rawCode)
            val versionCode = when {
                parsedCode != null -> parsedCode
                rawVersionName.isNotBlank() && compareVersionNames(rawVersionName, currentVersionName) > 0 ->
                    currentVersionCode + 1
                rawVersionName.isNotBlank() ->
                    currentVersionCode
                else -> return ParsedReleaseConfig.Invalid(
                    "Missing or invalid \"latestVersionCode\" (must be a positive number like ${currentVersionCode + 1}). Found: ${rawCode ?: "missing"}."
                )
            }

            if (rawUrl.isBlank()) {
                return ParsedReleaseConfig.Invalid(
                    "Missing \"apkUrl\" field in \"$APP_CONFIG_COLLECTION/$LATEST_RELEASE_DOC_ID\"."
                )
            }
            if (!isValidHttpsApkUrl(rawUrl)) {
                return ParsedReleaseConfig.Invalid(
                    "Field \"apkUrl\" must start with https:// (found \"$rawUrl\")."
                )
            }

            val versionName = rawVersionName.ifBlank { versionCode.toString() }
            val releaseNotes = firstNonBlankStringCI(
                normalized,
                listOf("releasenotes", "release_notes", "notes", "changelog", "description")
            )
            val sha256 = normalizeSha256(
                firstNonBlankStringCI(normalized, listOf("sha256", "checksum", "hash"))
            )
            val fileSizeBytes = parsePositiveLong(
                firstNonNullValueCI(normalized, listOf("filesizebytes", "file_size_bytes", "filesize", "size"))
            ) ?: 0L
            val mandatory = parseBoolean(
                firstNonNullValueCI(normalized, listOf("mandatory", "forceupdate", "force_update", "required"))
            )

            val rawWindowsExeUrl = firstNonBlankStringCI(
                normalized,
                listOf("windowsexeurl", "windows_exe_url", "exeurl", "exe_url", "desktopurl", "desktop_url", "windowsurl", "windows_url")
            )
            val validWindowsExeUrl = rawWindowsExeUrl.takeIf { isValidHttpsApkUrl(it) }.orEmpty()
            val windowsVersionName = firstNonBlankStringCI(
                normalized,
                listOf("windowsversionname", "windows_version_name", "windowsversion", "windows_version", "desktopversion", "desktop_version")
            )
            val windowsNotes = firstNonBlankStringCI(
                normalized,
                listOf("windowsnotes", "windows_notes", "desktopnotes", "desktop_notes")
            )
            val windowsFileSizeBytes = parsePositiveLong(
                firstNonNullValueCI(
                    normalized,
                    listOf("windowsfilesizebytes", "windows_file_size_bytes", "windowsfilesize", "windows_file_size")
                )
            ) ?: 0L

            return ParsedReleaseConfig.Valid(
                AppReleaseInfo(
                    latestVersionCode = versionCode,
                    latestVersionName = versionName,
                    apkUrl = rawUrl,
                    releaseNotes = releaseNotes,
                    sha256 = sha256,
                    fileSizeBytes = fileSizeBytes,
                    mandatory = mandatory,
                    windowsExeUrl = validWindowsExeUrl,
                    windowsVersionName = windowsVersionName,
                    windowsNotes = windowsNotes,
                    windowsFileSizeBytes = windowsFileSizeBytes
                )
            )
        }

        internal fun parseReleaseSnapshot(snapshot: DocumentSnapshot): AppReleaseInfo? {
            if (!snapshot.exists()) return null
            return (parseReleaseFields(snapshot.data.orEmpty()) as? ParsedReleaseConfig.Valid)?.release
        }

        fun buildManualRelease(rawUrl: String, currentVersionCode: Int): AppReleaseInfo? {
            val cleaned = rawUrl.trim()
            if (!isValidHttpsApkUrl(cleaned)) return null
            return AppReleaseInfo(
                latestVersionCode = currentVersionCode + 1,
                latestVersionName = "Direct APK",
                apkUrl = cleaned,
                releaseNotes = "Downloaded directly from your HTTPS update link.",
                isManualUpdate = true
            )
        }

        fun buildReleaseSetupTemplate(nextVersionCode: Int, nextVersionName: String): String {
            return """
                {
                  "latestVersionCode": $nextVersionCode,
                  "latestVersionName": "$nextVersionName",
                  "apkUrl": "$DEFAULT_RELEASE_APK_URL",
                  "releaseNotes": "Bug fixes and improvements"
                }
            """.trimIndent()
        }

        fun buildWindowsSetupTemplate(nextVersionCode: Int, nextVersionName: String): String {
            return """
                {
                  "latestVersionCode": $nextVersionCode,
                  "latestVersionName": "$nextVersionName",
                  "apkUrl": "$DEFAULT_RELEASE_APK_URL",
                  "releaseNotes": "Bug fixes and improvements",
                  "windowsExeUrl": "https://github.com/YOUR_USER/YOUR_REPO/releases/latest/download/ExamPulse-AI-Setup.exe",
                  "windowsVersionName": "$nextVersionName",
                  "windowsNotes": "Windows desktop companion with Google Sign-In & cloud sync"
                }
            """.trimIndent()
        }

        fun resolveWindowsDownloadUrl(rawUrl: String): String? {
            val cleaned = rawUrl.trim()
            if (!isValidHttpsApkUrl(cleaned)) return null
            return resolveDirectDownloadUrl(cleaned)
        }

        private fun readSnippetUtf8(stream: java.io.InputStream, maxBytes: Int): String {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            stream.use { input ->
                while (total < maxBytes) {
                    val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
            }
            return out.toString(Charsets.UTF_8.name())
        }

        private fun firstNonNullValueCI(fields: Map<String, Any?>, lowercaseKeys: List<String>): Any? {
            for (k in lowercaseKeys) {
                val value = fields[k]
                if (value != null) return value
            }
            return null
        }

        private fun firstNonBlankStringCI(fields: Map<String, Any?>, lowercaseKeys: List<String>): String {
            for (k in lowercaseKeys) {
                val value = fields[k]?.toString()?.trim().orEmpty()
                if (value.isNotBlank()) return value
            }
            return ""
        }

        private fun parsePositiveInt(raw: Any?): Int? {
            val n = when (raw) {
                is Number -> raw.toInt()
                is String -> raw.trim().toDoubleOrNull()?.toInt()
                else -> null
            }
            return n?.takeIf { it > 0 }
        }

        private fun parsePositiveLong(raw: Any?): Long? {
            val n = when (raw) {
                is Number -> raw.toLong()
                is String -> raw.trim().toDoubleOrNull()?.toLong()
                else -> null
            }
            return n?.takeIf { it > 0L }
        }

        private fun parseBoolean(raw: Any?): Boolean {
            return when (raw) {
                is Boolean -> raw
                is String -> raw.trim().equals("true", ignoreCase = true)
                else -> false
            }
        }
    }
}
