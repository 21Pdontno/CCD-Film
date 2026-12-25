package com.lx3.mfilm.ai

import com.google.gson.GsonBuilder
import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.encodePreviewJpeg
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

data class ToolCallSummary(
    val toolName: String,
    val summary: String,
    val ok: Boolean = true
)

data class DarkroomChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String, // "user" | "assistant"
    val text: String,
    val toolLogs: List<ToolCallSummary> = emptyList(),
    val snapshotPath: String? = null,
    val settingsSnapshot: DevelopSettings? = null,
    val photoName: String? = null,
    val exportReady: Boolean = false,
    val commitId: String? = null,
    val diffChips: List<ParamDiffChip> = emptyList(),
    val lookProposals: List<LookProposal> = emptyList(),
    val batchProposal: BatchPlanProposal? = null,
    val exportProposal: ExportProposal? = null,
    val portraitControlsOpen: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val safeToolLogs: List<ToolCallSummary>
        get() = @Suppress("USELESS_ELVIS") (toolLogs ?: emptyList())
    val safeDiffChips: List<ParamDiffChip>
        get() = @Suppress("USELESS_ELVIS") (diffChips ?: emptyList())
    val safeLookProposals: List<LookProposal>
        get() = @Suppress("USELESS_ELVIS") (lookProposals ?: emptyList())
}

data class ChatProjectSession(
    val id: String = UUID.randomUUID().toString(),
    val projectKey: String,
    val title: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<DarkroomChatMessage> = emptyList(),
    val commits: List<DarkroomCommit> = emptyList(),
    val headCommitId: String? = null,
    val headByPhoto: Map<String, String> = emptyMap(),
    val nextCommitSeq: Int = 1,
    val clippedPhotoKeys: List<String> = emptyList(),
    val styleRefPhotoKey: String? = null,
    val manualTweakNotes: List<String> = emptyList()
) {
    val safeMessages: List<DarkroomChatMessage>
        get() = @Suppress("USELESS_ELVIS") (messages ?: emptyList())
    val safeCommits: List<DarkroomCommit>
        get() = @Suppress("USELESS_ELVIS") (commits ?: emptyList())
    val safeHeadByPhoto: Map<String, String>
        get() = @Suppress("USELESS_ELVIS") (headByPhoto ?: emptyMap())
    val safeClippedPhotoKeys: List<String>
        get() = @Suppress("USELESS_ELVIS") (clippedPhotoKeys ?: emptyList())
    val safeManualTweakNotes: List<String>
        get() = @Suppress("USELESS_ELVIS") (manualTweakNotes ?: emptyList())
}

/**
 * On-device per-project chat history, Git-like non-destructive commit graph & preview snapshot store.
 * Keeps every shooting project's conversation context and version branches isolated locally with
 * path-traversal checks, atomic writes, preserved original root commits, and orphan snapshot cleanup.
 */
class DarkroomChatStore(context: Context) {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val chatsDir = File(context.filesDir, "ai_chats").apply { mkdirs() }
    private val snapsDir = File(chatsDir, "snaps").apply { mkdirs() }

    private fun safeId(raw: String): String? {
        val cleaned = raw.trim()
        return cleaned.takeIf { it.matches(SAFE_ID_REGEX) }
    }

    private fun safeChild(dir: File, filename: String): File? {
        val root = runCatching { dir.canonicalFile.toPath() }.getOrNull() ?: return null
        val target = runCatching { File(dir, filename).canonicalFile }.getOrNull() ?: return null
        return target.takeIf { it.toPath().startsWith(root) }
    }

    private fun deleteSnapshotIfOwned(path: String?) {
        if (path.isNullOrBlank()) return
        val root = runCatching { snapsDir.canonicalFile.toPath() }.getOrNull() ?: return
        val target = runCatching { File(path).canonicalFile }.getOrNull() ?: return
        if (target.toPath().startsWith(root) && target.isFile) {
            runCatching { target.delete() }
        }
    }

    private fun collectMessageSnapshots(messages: List<DarkroomChatMessage>): Set<String> {
        val out = mutableSetOf<String>()
        for (m in messages) {
            m.snapshotPath?.let(out::add)
            for (lp in m.safeLookProposals) lp.snapshotPath?.let(out::add)
        }
        return out
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun pruneCommitsKeepingRoots(commits: List<DarkroomCommit>, maxNonRoot: Int = 40): List<DarkroomCommit> {
        val roots = commits.filter { it.isOriginal }
        val nonRoots = commits.filter { !it.isOriginal }.takeLast(maxNonRoot)
        val keepIds = (roots + nonRoots).map { it.id }.toSet()
        return commits.filter { it.id in keepIds }
    }

    @Synchronized
    fun listSessions(): List<ChatProjectSession> {
        val files = chatsDir.listFiles { f ->
            f.isFile && f.extension.equals("json", true) && !f.name.endsWith(".corrupt.json", true)
        } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching { gson.fromJson(f.readText(Charsets.UTF_8), ChatProjectSession::class.java) }
                .onFailure {
                    System.err.println("[DarkroomChatStore] Corrupt session file ${f.name}: ${it.message}")
                }
                .getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    @Synchronized
    fun loadSession(id: String): ChatProjectSession? {
        val okId = safeId(id) ?: return null
        val f = safeChild(chatsDir, "$okId.json") ?: return null
        if (!f.isFile) return null
        return runCatching { gson.fromJson(f.readText(Charsets.UTF_8), ChatProjectSession::class.java) }
            .onFailure { System.err.println("[DarkroomChatStore] Failed loading $okId: ${it.message}") }
            .getOrNull()
    }

    @Synchronized
    fun saveSession(session: ChatProjectSession) {
        val okId = safeId(session.id) ?: return
        chatsDir.mkdirs()
        val target = safeChild(chatsDir, "$okId.json") ?: return
        val tmp = File.createTempFile("chat_${okId}_", ".tmp", chatsDir)
        try {
            tmp.writeText(gson.toJson(session), Charsets.UTF_8)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }

    @Synchronized
    fun getOrCreateForProject(projectKey: String, defaultTitle: String): ChatProjectSession {
        val existing = listSessions().firstOrNull { it.projectKey == projectKey }
        if (existing != null) return existing
        val created = ChatProjectSession(
            projectKey = projectKey,
            title = defaultTitle.trim().ifBlank { "默认暗房项目" }.take(28)
        )
        saveSession(created)
        return created
    }

    @Synchronized
    fun createSession(projectKey: String, title: String): ChatProjectSession {
        val session = ChatProjectSession(
            projectKey = projectKey,
            title = title.trim().ifBlank { "新暗房对话" }.take(28)
        )
        saveSession(session)
        return session
    }

    @Synchronized
    fun renameSession(sessionId: String, newTitle: String): ChatProjectSession? {
        val cur = loadSession(sessionId) ?: return null
        val updated = cur.copy(
            title = newTitle.trim().ifBlank { cur.title }.take(28),
            updatedAtMs = System.currentTimeMillis()
        )
        saveSession(updated)
        return updated
    }

    @Synchronized
    fun updateSession(sessionId: String, transform: (ChatProjectSession) -> ChatProjectSession): ChatProjectSession? {
        val cur = loadSession(sessionId) ?: return null
        val updated = transform(cur).copy(updatedAtMs = System.currentTimeMillis())
        saveSession(updated)
        return updated
    }

    @Synchronized
    fun appendMessage(sessionId: String, msg: DarkroomChatMessage): ChatProjectSession? =
        updateSession(sessionId) { cur ->
            val oldSnaps = collectMessageSnapshots(cur.safeMessages)
            val kept = (cur.safeMessages + msg).takeLast(80)
            val keptSnaps = collectMessageSnapshots(kept) + cur.safeCommits.mapNotNull { it.snapshotPath }
            (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
            cur.copy(messages = kept)
        }

    /** Ensure original root commit exists for the active photo before branching/committing. */
    @Synchronized
    fun ensureOriginalCommit(
        sessionId: String,
        photoKey: String,
        originalSnapshotPath: String?
    ): DarkroomCommit? {
        val cur = loadSession(sessionId) ?: return null
        val existing = cur.safeCommits.firstOrNull { it.isOriginal && it.photoKey == photoKey }
        if (existing != null) return existing
        val root = DarkroomCommit(
            id = "orig_${sha256Short(photoKey)}",
            shortCode = "原片",
            parentId = null,
            photoKey = photoKey,
            label = "原片",
            isOriginal = true,
            settings = DevelopSettings(),
            snapshotPath = originalSnapshotPath
        )
        val heads = cur.safeHeadByPhoto.toMutableMap()
        if (photoKey !in heads) heads[photoKey] = root.id
        val updated = cur.copy(
            commits = pruneCommitsKeepingRoots(cur.safeCommits + root),
            headCommitId = cur.headCommitId ?: root.id,
            headByPhoto = heads,
            updatedAtMs = System.currentTimeMillis()
        )
        saveSession(updated)
        return root
    }

    /** Append an immutable Git-like single-photo commit (auto-branching if head already has children!). */
    @Synchronized
    fun addSingleCommit(
        sessionId: String,
        photoKey: String,
        label: String,
        settings: DevelopSettings,
        diffChips: List<ParamDiffChip>,
        snapshotPath: String?
    ): DarkroomCommit? {
        val cur = loadSession(sessionId) ?: return null
        val commits = cur.safeCommits
        val photoHead = cur.safeHeadByPhoto[photoKey]
            ?: commits.lastOrNull { it.photoKey == photoKey }?.id
        val isBranch = photoHead != null && commits.any { it.parentId == photoHead }
        val seq = maxOf(cur.nextCommitSeq, commits.count { !it.isOriginal && !it.isBatch } + 1)
        val code = if (isBranch) "v${seq}b" else "v$seq"
        val node = DarkroomCommit(
            shortCode = code,
            parentId = photoHead,
            photoKey = photoKey,
            label = label.trim().ifBlank { code }.take(12),
            isBranch = isBranch,
            isBatch = false,
            settings = settings,
            snapshotPath = snapshotPath,
            diffChips = diffChips
        )
        val oldSnaps = commits.mapNotNull { it.snapshotPath }.toSet()
        val keptCommits = pruneCommitsKeepingRoots(commits + node)
        val keptSnaps = keptCommits.mapNotNull { it.snapshotPath }.toSet() + collectMessageSnapshots(cur.safeMessages)
        (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
        val heads = cur.safeHeadByPhoto.toMutableMap().apply { put(photoKey, node.id) }
        saveSession(
            cur.copy(
                commits = keptCommits,
                headCommitId = node.id,
                headByPhoto = heads,
                nextCommitSeq = seq + 1,
                manualTweakNotes = emptyList(),
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return node
    }

    /** Append an atomic batch commit storing every photo's before & after settings for 1-tap full rollback. */
    @Synchronized
    fun addBatchCommit(
        sessionId: String,
        label: String,
        before: Map<String, DevelopSettings>,
        after: Map<String, DevelopSettings>,
        snapshotPath: String? = null,
        nullBeforeKeys: Set<String> = emptySet()
    ): DarkroomCommit? {
        val cur = loadSession(sessionId) ?: return null
        val commits = cur.safeCommits
        val batchNum = commits.count { it.isBatch } + 1
        val node = DarkroomCommit(
            shortCode = "整组#$batchNum",
            parentId = cur.headCommitId,
            label = label.trim().ifBlank { "批量${after.size}张" }.take(14),
            isBatch = true,
            batchBefore = before,
            batchAfter = after,
            batchNullBeforeKeys = nullBeforeKeys,
            snapshotPath = snapshotPath
        )
        val oldSnaps = commits.mapNotNull { it.snapshotPath }.toSet()
        val keptCommits = pruneCommitsKeepingRoots(commits + node)
        val keptSnaps = keptCommits.mapNotNull { it.snapshotPath }.toSet() + collectMessageSnapshots(cur.safeMessages)
        (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
        saveSession(
            cur.copy(
                commits = keptCommits,
                headCommitId = node.id,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return node
    }

    @Synchronized
    fun clearMessages(sessionId: String): ChatProjectSession? {
        val cur = loadSession(sessionId) ?: return null
        collectMessageSnapshots(cur.safeMessages).forEach(::deleteSnapshotIfOwned)
        cur.safeCommits.mapNotNull { it.snapshotPath }.forEach(::deleteSnapshotIfOwned)
        val updated = cur.copy(
            messages = emptyList(),
            commits = emptyList(),
            headCommitId = null,
            headByPhoto = emptyMap(),
            nextCommitSeq = 1,
            manualTweakNotes = emptyList(),
            updatedAtMs = System.currentTimeMillis()
        )
        saveSession(updated)
        return updated
    }

    @Synchronized
    fun deleteSession(sessionId: String) {
        val okId = safeId(sessionId) ?: return
        loadSession(okId)?.let { s ->
            collectMessageSnapshots(s.safeMessages).forEach(::deleteSnapshotIfOwned)
            s.safeCommits.mapNotNull { it.snapshotPath }.forEach(::deleteSnapshotIfOwned)
        }
        safeChild(chatsDir, "$okId.json")?.delete()
    }

    fun saveSnapshot(msgId: String, bmp: Bitmap): String? = runCatching {
        val okId = safeId(msgId) ?: return null
        snapsDir.mkdirs()
        val target = safeChild(snapsDir, "$okId.jpg") ?: return null
        val tmp = File.createTempFile("snap_", ".tmp", snapsDir)
        try {
            tmp.writeBytes(bmp.encodePreviewJpeg(maxDim = 560, quality = 84))
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            target.absolutePath
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
        }
    }.onFailure { System.err.println("[DarkroomChatStore] saveSnapshot failed: ${it.message}") }.getOrNull()

    companion object {
        private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,80}$")
    }
}
