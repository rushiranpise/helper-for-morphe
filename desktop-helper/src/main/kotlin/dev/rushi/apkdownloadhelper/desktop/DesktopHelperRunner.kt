package dev.rushi.apkdownloadhelper.desktop

import dev.rushi.apkdownloadhelper.DOWNLOAD_FILE_KIND_SET
import dev.rushi.apkdownloadhelper.HelperLog
import dev.rushi.apkdownloadhelper.SPLIT_ARCHIVE_FILE_KINDS
import dev.rushi.apkdownloadhelper.TAG
import dev.rushi.apkdownloadhelper.download.compareVersionNames
import dev.rushi.apkdownloadhelper.download.isSplitApkContainer
import dev.rushi.apkdownloadhelper.download.isStandaloneApkArchive
import dev.rushi.apkdownloadhelper.download.packageSplitArchive
import dev.rushi.apkdownloadhelper.download.readNestedManifest
import dev.rushi.apkdownloadhelper.download.readStandaloneManifest
import dev.rushi.apkdownloadhelper.download.readXapkManifest
import dev.rushi.apkdownloadhelper.download.sanitizeFileName
import dev.rushi.apkdownloadhelper.download.sourceFailureMessage
import dev.rushi.apkdownloadhelper.download.versionNameEquals
import dev.rushi.apkdownloadhelper.sources.ARCH_RANK_MISMATCH
import dev.rushi.apkdownloadhelper.sources.SourceAppNotFoundException
import dev.rushi.apkdownloadhelper.sources.SourceNotHostedException
import dev.rushi.apkdownloadhelper.sources.SplitSearchPass
import dev.rushi.apkdownloadhelper.sources.SplitSearchPlan
import dev.rushi.apkdownloadhelper.sources.archMatchRank
import dev.rushi.apkdownloadhelper.sources.runSourceLookup
import dev.rushi.apkdownloadhelper.ui.model.CandidateDownloadFile
import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.DownloadedApkMetadata
import dev.rushi.apkdownloadhelper.ui.model.FormFactor
import dev.rushi.apkdownloadhelper.ui.model.HelperRequest
import dev.rushi.apkdownloadhelper.ui.model.ResolveOutcome
import dev.rushi.apkdownloadhelper.ui.model.formFactorBlindSources
import dev.rushi.apkdownloadhelper.ui.model.identityKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

/** Runs one `--morphe-request` call from Morphe Desktop and returns the process exit code. */
internal object DesktopHelperRunner {

    fun run(requestFile: File): Int {
        val requestDir = requestFile.absoluteFile.parentFile ?: File(".").absoluteFile
        val parsed = try {
            helperJson.fromJson(requestFile.readText(), HelperRequestJson::class.java)
        } catch (error: Throwable) {
            writeResult(requestDir, message = "Could not read the request: ${error.message ?: "invalid JSON"}")
            return 1
        }
        if (parsed == null || parsed.packageName.isBlank()) {
            writeResult(requestDir, message = "The request has no package name.")
            return 1
        }
        val outputDir = File(parsed.outputDir.ifBlank { File(requestDir, "output").absolutePath }).absoluteFile
        outputDir.mkdirs()
        return try {
            runBlocking { DesktopRun(toHelperRequest(parsed), requestDir, outputDir).execute() }
        } catch (error: Throwable) {
            HelperLog.e(TAG, "Desktop helper failed", error)
            writeResult(requestDir, message = "Helper error: ${error.message ?: error.javaClass.simpleName}".take(300))
            1
        }
    }

    private fun toHelperRequest(json: HelperRequestJson): HelperRequest {
        val webSearchUrl = HelperRequest.webSearchUrlOrNull(json.webSearchUrl)
        val fallback = json.fallbackWebUrl.trim().takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        } ?: "https://www.apkmirror.com/?post_type=app_release&searchtype=app&s=${json.packageName}"
        return HelperRequest(
            callerPackage = json.caller?.name?.takeIf { it.isNotBlank() } ?: "morphe-desktop",
            packageName = json.packageName.trim(),
            appName = json.appName.ifBlank { json.packageName },
            versionName = json.versionName?.takeIf { it.isNotBlank() },
            versionCode = null,
            versionCodes = json.versionCodes.map { it.toLong() }.filter { it > 0L }.toSet(),
            compatibleVersionNames = json.compatibleVersionNames.filter { it.isNotBlank() }.toSet(),
            compatibleVersionCodes = emptySet(),
            supportedAbis = json.supportedAbis.filter { it.isNotBlank() },
            requestedFileType = json.fileType?.takeIf { it.isNotBlank() },
            allowSplitArchive = json.allowSplitArchive,
            stockInstallRequired = json.stockInstallRequired,
            fallbackWebUrl = fallback,
            sourceHintUrls = listOfNotNull(webSearchUrl),
            deviceVersionCode = json.deviceVersionCode?.takeIf { it > 0L },
            minSdk = json.minSdk?.takeIf { it > 0 },
            appColor = parseAppColor(json.appColor),
            webSearchUrl = webSearchUrl,
            runningFormFactor = FormFactor.MOBILE
        )
    }

    private fun parseAppColor(value: String?): Int? {
        val hex = value?.trim()?.removePrefix("#")?.takeIf { it.length == 6 || it.length == 8 } ?: return null
        val parsed = hex.toLongOrNull(16) ?: return null
        return if (hex.length == 6) (0xFF000000L or parsed).toInt() else parsed.toInt()
    }

    private fun writeResult(requestDir: File, message: String? = null, source: String? = null) {
        runCatching {
            writeAtomically(
                File(requestDir, "result.json"),
                helperJson.toJson(HelperResultJson(message = message, source = source))
            )
        }
    }

    private class DesktopRun(
        private val request: HelperRequest,
        private val requestDir: File,
        private val outputDir: File
    ) {
        private val sources = DesktopSources()
        private val progressFile = File(requestDir, "progress.json")
        private val stagedFiles = Collections.synchronizedList(mutableListOf<File>())
        private val cancelled = AtomicBoolean(false)
        private var lastProgressWrite = 0L
        private var lastFailure: String? = null

        suspend fun execute(): Int {
            // Desktop sends SIGTERM on Cancel. Stop the download and remove the
            // staged .part and .seg files before the process goes away.
            val hook = Thread {
                cancelled.set(true)
                runCatching { sources.downloader.cancelCurrent() }
                cleanupStagedFiles()
            }
            Runtime.getRuntime().addShutdownHook(hook)
            try {
                val ordered = DESKTOP_SOURCES.sortedBy { it in request.formFactorBlindSources() }
                var lastError: String? = null
                if (request.hasRequestedVersionRequest) {
                    for (pass in SplitSearchPlan.passes(request)) {
                        for (source in ordered) {
                            if (SplitSearchPlan.deferSource(source, pass)) continue
                            val outcome = findCandidates(request, source, CandidateOption.REQUESTED)
                            outcome.errorMessage?.takeIf { outcome.candidates.isEmpty() }?.let { message ->
                                HelperLog.w(TAG, "Fast Mode: ${source.label}: $message")
                                lastError = message
                            }
                            val stopping = outcome.candidates.withIndex().filter { (_, candidate) ->
                                fastModeCouldStop(request, candidate) &&
                                    request.acceptsCandidateFormat(candidate.fileKind)
                            }
                            val allowed = stopping.filter { (_, candidate) ->
                                SplitSearchPlan.acceptsCandidate(request, candidate, pass)
                            }
                            val exact = allowed
                                .filter { (_, candidate) -> request.matchesRequestedVersionStrict(candidate) }
                                .filter { (_, candidate) ->
                                    archMatchRank(candidate.variantLabel ?: candidate.variantTag, request.availableAbis) !=
                                        ARCH_RANK_MISMATCH
                                }
                                .minWithOrNull(
                                    compareBy(
                                        { request.fileKindPriority(it.value.fileKind) },
                                        { archMatchRank(it.value.variantLabel ?: it.value.variantTag, request.availableAbis) },
                                        { it.index }
                                    )
                                )
                                ?.value
                            if (exact == null) {
                                if (pass == SplitSearchPass.PLAIN &&
                                    stopping.isEmpty() &&
                                    outcome.candidates.isEmpty() &&
                                    outcome.errorMessage == null
                                ) {
                                    HelperLog.i(TAG, "Fast Mode: no exact match on ${source.label}.")
                                }
                                continue
                            }
                            if (!exact.directDownload) {
                                HelperLog.i(
                                    TAG,
                                    "Fast Mode: ${source.label} has ${exact.versionDisplay} behind a captcha; " +
                                        "the desktop helper cannot solve it, trying the next source."
                                )
                                continue
                            }
                            HelperLog.i(
                                TAG,
                                "Fast Mode: found ${exact.versionDisplay} on ${source.label} " +
                                    "(${exact.fileKind.uppercase(Locale.US)}); downloading."
                            )
                            if (deliver(exact)) return 0
                            lastError = lastFailure
                        }
                    }
                } else {
                    for (source in ordered) {
                        val outcome = findCandidates(request, source, CandidateOption.LATEST)
                        outcome.errorMessage?.takeIf { outcome.candidates.isEmpty() }?.let { message ->
                            HelperLog.w(TAG, "Fast Mode: ${source.label}: $message")
                            lastError = message
                        }
                        val visible = outcome.candidates.filter { candidate ->
                            SplitSearchPlan.acceptsCandidate(request, candidate, SplitSearchPass.PLAIN) &&
                                request.acceptsCandidateFormat(candidate.fileKind)
                        }
                        val best = latestCandidate(request, visible)
                        if (best == null) {
                            HelperLog.i(TAG, "Fast Mode: no latest match on ${source.label}.")
                            continue
                        }
                        if (!best.directDownload) {
                            HelperLog.i(
                                TAG,
                                "Fast Mode: ${source.label} has ${best.versionDisplay} behind a captcha; " +
                                    "the desktop helper cannot solve it, trying the next source."
                            )
                            continue
                        }
                        HelperLog.i(
                            TAG,
                            "Fast Mode: found latest ${best.versionDisplay} on ${source.label} " +
                                "(${best.fileKind.uppercase(Locale.US)}); downloading."
                        )
                        if (deliver(best)) return 0
                        lastError = lastFailure
                    }
                }
                val versionLabel = request.versionName?.takeIf { it.isNotBlank() } ?: "any version"
                val message = buildString {
                    append("No source had ${request.packageName} $versionLabel for the request.")
                    lastError?.takeIf { it.isNotBlank() }?.let { append(" Last error: $it") }
                }.take(300)
                HelperLog.w(TAG, message)
                writeResult(requestDir, message = message)
                return 1
            } catch (error: CancellationException) {
                HelperLog.i(TAG, "Cancelled.")
                writeResult(requestDir, message = "Cancelled.")
                return 2
            } finally {
                runCatching { Runtime.getRuntime().removeShutdownHook(hook) }
                cleanupStagedFiles()
            }
        }

        /** Deletes the staged .part/.seg files this run made in the request folder. */
        private fun cleanupStagedFiles() {
            val files = synchronized(stagedFiles) { stagedFiles.toList() }.toMutableList()
            runCatching {
                requestDir.listFiles()?.forEach { file ->
                    if (file.name.endsWith(".part") || file.name.contains(".part.seg")) files += file
                }
            }
            for (file in files.distinct()) {
                var tries = 0
                while (file.exists() && tries < 5) {
                    if (file.delete()) break
                    tries++
                    runCatching { Thread.sleep(100L) }
                }
            }
        }

        private suspend fun findCandidates(
            request: HelperRequest,
            source: DownloadSource,
            option: CandidateOption
        ): ResolveOutcome {
            val parser = sources.parsers[source] ?: return ResolveOutcome(candidates = emptyList())
            val lookup = runSourceLookup { parser.findCandidates(request, option) }
            lookup.exceptionOrNull()?.takeIf { it is SourceAppNotFoundException }?.let { notFound ->
                return ResolveOutcome(
                    candidates = emptyList(),
                    notFoundMessage = if (notFound is SourceNotHostedException) {
                        notFound.message ?: "listed but not hosted"
                    } else {
                        "no listing for ${request.packageName}"
                    }
                )
            }
            lookup.exceptionOrNull()?.let { error ->
                return ResolveOutcome(candidates = emptyList(), errorMessage = sourceFailureMessage(source, error))
            }
            val raw = lookup.getOrDefault(emptyList()).distinctBy(DownloadCandidate::identityKey)
            val candidates = when (option) {
                CandidateOption.REQUESTED -> {
                    if (!request.hasRequestedVersionRequest) {
                        emptyList()
                    } else {
                        buildList {
                            addAll(raw.filter(request::isRequestedMatch))
                            if (none { it.option == CandidateOption.REQUESTED }) {
                                parser.requestedFallbackCandidate(request)?.let(::add)
                            }
                        }
                            .distinctBy(DownloadCandidate::identityKey)
                            .sortedBy { it.sortIndex }
                    }
                }
                CandidateOption.LATEST -> buildList {
                    addAll(
                        raw.filter { it.option == CandidateOption.LATEST }
                            .filter { request.requestsVariantBuild || !it.hasVariantBuildMarker }
                    )
                    if (none { it.option == CandidateOption.LATEST }) {
                        parser.latestFallbackCandidate(request)?.let(::add)
                    }
                }
                    .distinctBy(DownloadCandidate::identityKey)
                    .sortedBy { it.sortIndex }
                CandidateOption.MANUAL -> emptyList()
            }
            return ResolveOutcome(candidates = candidates)
        }

        /** A candidate Fast Mode would download without asking. Web-search links do not count. */
        private fun fastModeCouldStop(request: HelperRequest, candidate: DownloadCandidate): Boolean =
            !candidate.syntheticFallback &&
                !candidate.opensOnlyWebSearch &&
                (candidate.directDownload || candidate.captchaUrl != null) &&
                request.matchesRequestedVersionStrict(candidate)

        /** The newest direct-download candidate for a request without a version. */
        private fun latestCandidate(
            request: HelperRequest,
            candidates: List<DownloadCandidate>
        ): DownloadCandidate? {
            val requested = request.requestedVersionName
            val newer = candidates
                .filter { it.directDownload && it.versionName != null }
                .filter {
                    archMatchRank(it.variantLabel ?: it.variantTag, request.availableAbis) !=
                        ARCH_RANK_MISMATCH
                }
                .filter { request.requestsVariantBuild || !it.hasVariantBuildMarker }
                .filter { candidate ->
                    requested == null || compareVersionNames(candidate.versionName, requested) > 0
                }
            return newer.maxWithOrNull(
                Comparator<DownloadCandidate> { a, b ->
                    val byVersion = compareVersionNames(b.versionName, a.versionName)
                    if (byVersion != 0) {
                        byVersion
                    } else {
                        val byArch = archMatchRank(b.variantLabel ?: b.variantTag, request.availableAbis)
                            .compareTo(archMatchRank(a.variantLabel ?: a.variantTag, request.availableAbis))
                        if (byArch != 0) byArch else a.sortIndex.compareTo(b.sortIndex)
                    }
                }
            )
        }

        private suspend fun deliver(candidate: DownloadCandidate): Boolean {
            val files = candidate.files.ifEmpty {
                listOf(
                    CandidateDownloadFile(
                        url = candidate.url,
                        fileName = "${candidate.packageName}-${candidate.versionName ?: "latest"}.${candidate.fileKind}"
                            .sanitizeFileName()
                    )
                )
            }
            val attemptFiles = mutableListOf<File>()
            return try {
                updateProgress(message = "Downloading from ${candidate.source.label}", force = true)
                val fallbackBase = "${candidate.packageName}-${candidate.versionName ?: "latest"}".sanitizeFileName()
                val downloaded: File
                val baseName: String
                val sourceExtension: String
                if (files.size == 1) {
                    val downloadFile = files.single()
                    val safeName = downloadFile.fileName.sanitizeFileName().ifBlank {
                        "${candidate.packageName}-${candidate.versionName ?: "latest"}.${candidate.fileKind}"
                            .sanitizeFileName()
                    }
                    val staged = File(
                        requestDir,
                        "$safeName.${candidate.source.name.lowercase(Locale.US)}.part".sanitizeFileName()
                    )
                    attemptFiles += staged
                    stagedFiles += staged
                    staged.delete()
                    sources.downloader.prepare()
                    sources.downloader.downloadToFile(
                        download = downloadFile,
                        target = staged,
                        maxConnections = 4,
                        onProgress = { copied, total ->
                            updateProgress(copied, total, "Downloading from ${candidate.source.label}")
                        }
                    )
                    verifySha256(downloadFile, staged)
                    downloaded = staged
                    val extension = safeName.substringAfterLast('.', "").lowercase(Locale.US)
                    sourceExtension = extension.takeIf { it in DOWNLOAD_FILE_KIND_SET }
                        ?: candidate.fileKind.lowercase(Locale.US).takeIf { it in DOWNLOAD_FILE_KIND_SET }
                        ?: "apk"
                    baseName = if (extension in DOWNLOAD_FILE_KIND_SET && safeName.contains('.')) {
                        safeName.substringBeforeLast('.').takeIf { it.isNotBlank() && !it.equals("base", true) }
                            ?: fallbackBase
                    } else {
                        safeName
                    }
                } else {
                    val knownTotal = files.mapNotNull { it.size }.sum().takeIf { it > 0L }
                    var completed = 0L
                    val parts = files.mapIndexed { index, file ->
                        val staged = File(
                            requestDir,
                            "${candidate.packageName}-${candidate.source.name}-split_$index.part".sanitizeFileName()
                        )
                        attemptFiles += staged
                        stagedFiles += staged
                        staged.delete()
                        sources.downloader.prepare()
                        sources.downloader.downloadToFile(
                            download = file,
                            target = staged,
                            maxConnections = 4,
                            onProgress = { copied, total ->
                                updateProgress(
                                    completed + copied,
                                    knownTotal ?: total,
                                    "Downloading from ${candidate.source.label}"
                                )
                            }
                        )
                        verifySha256(file, staged)
                        completed += staged.length()
                        staged to file.fileName.ifBlank { "split_$index.apk" }.sanitizeFileName()
                    }
                    val archiveName =
                        "${candidate.packageName}-${candidate.versionName ?: "latest"}-${candidate.source.label}.apks"
                            .sanitizeFileName()
                    val archive = File(requestDir, "$archiveName.part")
                    attemptFiles += archive
                    stagedFiles += archive
                    archive.delete()
                    packageSplitArchive(archive, parts)
                    downloaded = archive
                    baseName = archiveName.removeSuffix(".apks")
                    sourceExtension = "apks"
                }
                validateArtifact(candidate, downloaded)
                val finalFile = moveToOutput(downloaded, baseName, sourceExtension, candidate)
                val host = sourceHost(candidate, files)
                writeResult(requestDir, message = null, source = host)
                updateProgress(
                    downloadedBytes = finalFile.length(),
                    totalBytes = finalFile.length(),
                    message = "Done",
                    force = true
                )
                HelperLog.i(
                    TAG,
                    "Delivered ${finalFile.name} (${finalFile.length()} bytes) from ${candidate.source.label}"
                )
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val message = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                HelperLog.w(TAG, "Fast Mode: ${candidate.source.label} download failed: $message")
                lastFailure = "${candidate.source.label}: $message"
                false
            } finally {
                attemptFiles.forEach { runCatching { it.delete() } }
            }
        }

        private fun verifySha256(download: CandidateDownloadFile, file: File) {
            val expected = download.expectedSha256?.trim()?.lowercase(Locale.US)
                ?.takeIf { it.length == 64 && it.all { ch -> ch.isDigit() || ch in 'a'..'f' } }
                ?: return
            val actual = sha256HexOf(file)
                ?: throw IllegalStateException("Could not read the downloaded file for its SHA-256 check.")
            if (!actual.equals(expected, ignoreCase = true)) {
                throw IllegalStateException(
                    "Downloaded file failed its SHA-256 check (expected $expected, got $actual)."
                )
            }
            HelperLog.i(TAG, "SHA-256 verified for ${file.name}")
        }

        private fun validateArtifact(candidate: DownloadCandidate, file: File) {
            val metadata = readDesktopMetadata(file, request.packageName)
                ?: throw IllegalStateException("Downloaded file could not be read as an APK.")
            val mismatches = buildList {
                if (metadata.packageName != request.packageName) {
                    add("package is ${metadata.packageName}, requested ${request.packageName}")
                }
                if (candidate.hasVariantBuildMarker && !request.requestsVariantBuild) {
                    add("the source offered a secondary build Morphe cannot patch")
                }
                if (candidate.option == CandidateOption.REQUESTED) {
                    val requestedNames = request.knownVersionNames
                    if (requestedNames.isNotEmpty() && requestedNames.none { metadata.versionName.versionNameEquals(it) }) {
                        add("version is ${metadata.versionName ?: "unknown"}, requested ${requestedNames.joinToString()}")
                    }
                }
                if (candidate.option == CandidateOption.LATEST && request.requestedVersionName != null) {
                    val found = metadata.versionName
                    if (found != null && compareVersionNames(found, request.requestedVersionName) <= 0) {
                        add("version $found is not newer than ${request.requestedVersionName}")
                    }
                }
            }
            if (mismatches.isNotEmpty()) {
                throw IllegalStateException("Downloaded file does not match the request (${mismatches.joinToString("; ")}).")
            }
        }

        private fun readDesktopMetadata(file: File, expectedPackage: String): DownloadedApkMetadata? {
            if (file.isStandaloneApkArchive() || file.extension.equals("apk", ignoreCase = true)) {
                readStandaloneManifest(file)?.let { return it }
            }
            val container = runCatching {
                ZipFile(file).use { zip ->
                    val entries = zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                        .sortedByDescending { entry ->
                            val name = entry.name.substringAfterLast('/')
                            when {
                                name.equals("base.apk", ignoreCase = true) -> 3
                                name.contains("base", ignoreCase = true) -> 2
                                else -> 1
                            }
                        }
                    val nested = entries.firstNotNullOfOrNull { entry -> readNestedManifest(zip, entry) }
                    nested?.takeIf { it.packageName == expectedPackage }
                        ?: readXapkManifest(zip)
                        ?: nested
                }
            }.getOrNull()
            return container ?: readStandaloneManifest(file)
        }

        private fun moveToOutput(
            downloaded: File,
            baseName: String,
            sourceExtension: String,
            candidate: DownloadCandidate
        ): File {
            // The staged file ends in .part, so use the source's extension to name
            // the result: an XAPK stays an XAPK instead of turning into an APKM.
            val extension = when {
                downloaded.isStandaloneApkArchive() -> "apk"
                downloaded.isSplitApkContainer() -> sourceExtension.takeIf { it in SPLIT_ARCHIVE_FILE_KINDS } ?: "apkm"
                else -> sourceExtension.takeIf { it in DOWNLOAD_FILE_KIND_SET }
                    ?: candidate.fileKind.lowercase(Locale.US).takeIf { it in DOWNLOAD_FILE_KIND_SET }
                    ?: "apk"
            }
            val base = baseName.sanitizeFileName().ifBlank {
                "${candidate.packageName}-${candidate.versionName ?: "latest"}".sanitizeFileName()
            }
            val target = File(outputDir, "$base.$extension")
            target.delete()
            try {
                Files.move(
                    downloaded.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (unsupported: AtomicMoveNotSupportedException) {
                Files.move(downloaded.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            return target
        }

        private fun sourceHost(candidate: DownloadCandidate, files: List<CandidateDownloadFile>): String? {
            val url = files.firstOrNull()?.url ?: candidate.url
            return runCatching { java.net.URI(url).host }.getOrNull()?.takeIf { HOST_PATTERN.matches(it) }
        }

        private fun updateProgress(
            downloadedBytes: Long = 0L,
            totalBytes: Long = 0L,
            message: String,
            force: Boolean = false
        ) {
            val now = System.currentTimeMillis()
            if (!force && now - lastProgressWrite < 250L) return
            lastProgressWrite = now
            runCatching {
                writeAtomically(
                    progressFile,
                    helperJson.toJson(
                        HelperProgressJson(
                            downloadedBytes = downloadedBytes.takeIf { it >= 0L },
                            totalBytes = totalBytes.takeIf { it > 0L },
                            message = message
                        )
                    )
                )
            }
        }

        private fun sha256HexOf(file: File): String? = runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

        private companion object {
            val HOST_PATTERN = Regex("[A-Za-z0-9.-]{1,253}")
        }
    }
}
