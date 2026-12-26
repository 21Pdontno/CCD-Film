package com.lx3.mfilm.ai

import com.lx3.mfilm.model.DevelopSettings
import com.lx3.mfilm.platform.Bitmap
import com.lx3.mfilm.platform.Context
import com.lx3.mfilm.platform.DarkroomDatabaseProvider
import com.lx3.mfilm.platform.encodePreviewJpeg
import com.lx3.mfilm.settings.AtomicFileIo
import com.lx3.mfilm.settings.DarkroomJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@Serializable
data class ToolCallSummary(
    val toolName: String,
    val summary: String,
    val ok: Boolean = true
)

@Serializable
data class DarkroomChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val seq: Long = 0L,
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
    val widgets: List<DarkroomWidgetType> = emptyList(),
    val reasoningText: String? = null,
    val mode: String = "ACT",
    val timestampMs: Long = System.currentTimeMillis()
) {
    val safeToolLogs: List<ToolCallSummary> get() = toolLogs
    val safeDiffChips: List<ParamDiffChip> get() = diffChips
    val safeLookProposals: List<LookProposal> get() = lookProposals
    val safeWidgets: List<DarkroomWidgetType> get() = widgets
    val safeMode: String get() = mode
}

@Serializable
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
    val manualTweakNotes: List<String> = emptyList(),
    val memory: ProjectMemoryBrief = ProjectMemoryBrief(),
    val lockedDomains: Set<String> = emptySet(),
    val agentMode: String = "ACT",
    val deepThinking: Boolean = false
) {
    val safeMessages: List<DarkroomChatMessage> get() = messages
    val safeCommits: List<DarkroomCommit> get() = commits
    val safeHeadByPhoto: Map<String, String> get() = headByPhoto
    val safeClippedPhotoKeys: List<String> get() = clippedPhotoKeys
    val safeManualTweakNotes: List<String> get() = manualTweakNotes
    val safeMemory: ProjectMemoryBrief get() = memory
    val safeLockedDomains: Set<String> get() = lockedDomains
    val safeAgentMode: AgentMode
        get() = if (agentMode.equals("DISCUSS", ignoreCase = true)) AgentMode.DISCUSS else AgentMode.ACT
}

/**
 * SQLDelight-backed per-project chat history, Git-like non-destructive commit graph & snapshot store.
 * Replaces flat JSON session files with transactional SQLite tables, monotonic message sequence numbers
 * (permanently fixing rolling-compaction infinite loops), and Okio atomic snapshot writes.
 */
class DarkroomChatStore(context: Context) {
    private val db = DarkroomDatabaseProvider.get(context)
    private val q = db.darkroomQueries
    private val chatsDir = File(context.filesDir, "ai_chats").apply { mkdirs() }
    private val snapsDir = File(chatsDir, "snaps").apply { mkdirs() }

    init {
        migrateLegacyJsonSessionsIfNeeded()
    }

    private fun migrateLegacyJsonSessionsIfNeeded() {
        runCatching {
            if (q.selectAllSessions().executeAsList().isNotEmpty()) return
            val files = chatsDir.listFiles { f ->
                f.isFile && f.extension.equals("json", true) && !f.name.endsWith(".corrupt.json", true)
            } ?: return
            for (f in files) {
                runCatching {
                    val s = DarkroomJson.decodeFromString<ChatProjectSession>(f.readText(Charsets.UTF_8))
                    saveSession(s)
                }
            }
        }
    }

    private fun safeId(raw: String): String? = raw.trim().takeIf { it.matches(SAFE_ID_REGEX) }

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
            for (lp in m.lookProposals) lp.snapshotPath?.let(out::add)
        }
        return out
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun rowToSession(row: com.lx3.mfilm.db.Chat_session): ChatProjectSession {
        val messages = q.selectMessagesBySession(row.id).executeAsList().mapNotNull { m ->
            runCatching { DarkroomJson.decodeFromString<DarkroomChatMessage>(m.payload_json).copy(seq = m.seq) }.getOrNull()
        }
        val commits = q.selectCommitsBySession(row.id).executeAsList().mapNotNull { c ->
            runCatching { DarkroomJson.decodeFromString<DarkroomCommit>(c.payload_json) }.getOrNull()
        }
        return ChatProjectSession(
            id = row.id,
            projectKey = row.project_key,
            title = row.title,
            createdAtMs = row.created_at_ms,
            updatedAtMs = row.updated_at_ms,
            messages = messages,
            commits = commits,
            headCommitId = row.head_commit_id,
            headByPhoto = runCatching { DarkroomJson.decodeFromString<Map<String, String>>(row.head_by_photo_json) }.getOrDefault(emptyMap()),
            nextCommitSeq = row.next_commit_seq.toInt(),
            clippedPhotoKeys = runCatching { DarkroomJson.decodeFromString<List<String>>(row.clipped_photo_keys_json) }.getOrDefault(emptyList()),
            styleRefPhotoKey = row.style_ref_photo_key,
            manualTweakNotes = runCatching { DarkroomJson.decodeFromString<List<String>>(row.manual_tweak_notes_json) }.getOrDefault(emptyList()),
            memory = runCatching { DarkroomJson.decodeFromString<ProjectMemoryBrief>(row.memory_json) }.getOrDefault(ProjectMemoryBrief()),
            lockedDomains = runCatching { DarkroomJson.decodeFromString<Set<String>>(row.locked_domains_json) }.getOrDefault(emptySet()),
            agentMode = row.agent_mode,
            deepThinking = row.deep_thinking != 0L
        )
    }

    @Synchronized
    fun listSessions(): List<ChatProjectSession> =
        q.selectAllSessions().executeAsList().map(::rowToSession)

    @Synchronized
    fun loadSession(id: String): ChatProjectSession? {
        val okId = safeId(id) ?: return null
        val row = q.selectSessionById(okId).executeAsOneOrNull() ?: return null
        return rowToSession(row)
    }

    @Synchronized
    fun saveSession(session: ChatProjectSession) {
        val okId = safeId(session.id) ?: return
        db.transaction {
            upsertSessionRow(session.copy(id = okId))
            q.deleteMessagesBySession(okId)
            var nextSeq = 1L
            for (m in session.messages.takeLast(MAX_MESSAGES_PER_SESSION)) {
                val seq = if (m.seq >= nextSeq) m.seq else nextSeq
                nextSeq = seq + 1L
                val encoded = m.copy(seq = seq)
                q.insertMessage(encoded.id, okId, seq, encoded.role, DarkroomJson.encodeToString(encoded), encoded.timestampMs)
            }
            q.deleteCommitsBySession(okId)
            val roots = session.commits.filter { it.isOriginal }
            val nonRoots = session.commits.filter { !it.isOriginal }.takeLast(MAX_NON_ROOT_COMMITS)
            for (c in (roots + nonRoots)) {
                q.insertCommit(c.id, okId, c.photoKey, if (c.isOriginal) 1L else 0L, DarkroomJson.encodeToString(c), c.timestampMs)
            }
        }
    }

    private fun upsertSessionRow(session: ChatProjectSession) {
        q.upsertSession(
            id = session.id,
            project_key = session.projectKey,
            title = session.title,
            created_at_ms = session.createdAtMs,
            updated_at_ms = session.updatedAtMs,
            head_commit_id = session.headCommitId,
            head_by_photo_json = DarkroomJson.encodeToString(session.headByPhoto),
            next_commit_seq = session.nextCommitSeq.toLong(),
            clipped_photo_keys_json = DarkroomJson.encodeToString(session.clippedPhotoKeys),
            style_ref_photo_key = session.styleRefPhotoKey,
            manual_tweak_notes_json = DarkroomJson.encodeToString(session.manualTweakNotes),
            memory_json = DarkroomJson.encodeToString(session.memory),
            locked_domains_json = DarkroomJson.encodeToString(session.lockedDomains),
            agent_mode = session.agentMode,
            deep_thinking = if (session.deepThinking) 1L else 0L
        )
    }

    @Synchronized
    fun getOrCreateForProject(projectKey: String, defaultTitle: String): ChatProjectSession {
        q.selectFirstSessionByProject(projectKey).executeAsOneOrNull()?.let { return rowToSession(it) }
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
    fun renameSession(sessionId: String, newTitle: String): ChatProjectSession? =
        updateSession(sessionId) { cur -> cur.copy(title = newTitle.trim().ifBlank { cur.title }.take(28)) }

    @Synchronized
    fun updateSession(sessionId: String, transform: (ChatProjectSession) -> ChatProjectSession): ChatProjectSession? {
        val cur = loadSession(sessionId) ?: return null
        val updated = transform(cur).copy(updatedAtMs = System.currentTimeMillis())
        saveSession(updated)
        return updated
    }

    @Synchronized
    fun appendMessage(sessionId: String, msg: DarkroomChatMessage): ChatProjectSession? {
        val okId = safeId(sessionId) ?: return null
        val cur = loadSession(okId) ?: return null
        val oldSnaps = collectMessageSnapshots(cur.messages)
        val nextSeq = (q.maxMessageSeqForSession(okId).executeAsOneOrNull() ?: 0L) + 1L
        val stamped = msg.copy(seq = nextSeq)
        val now = System.currentTimeMillis()
        db.transaction {
            q.insertMessage(stamped.id, okId, nextSeq, stamped.role, DarkroomJson.encodeToString(stamped), stamped.timestampMs)
            q.deleteOldMessagesKeepingLast(okId, okId, MAX_MESSAGES_PER_SESSION.toLong())
            upsertSessionRow(cur.copy(updatedAtMs = now))
        }
        val reloaded = loadSession(okId) ?: return null
        val keptSnaps = collectMessageSnapshots(reloaded.messages) + reloaded.commits.mapNotNull { it.snapshotPath }
        (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
        return reloaded
    }

    @Synchronized
    fun ensureOriginalCommit(
        sessionId: String,
        photoKey: String,
        originalSnapshotPath: String?
    ): DarkroomCommit? {
        val cur = loadSession(sessionId) ?: return null
        cur.commits.firstOrNull { it.isOriginal && it.photoKey == photoKey }?.let { return it }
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
        val heads = cur.headByPhoto.toMutableMap()
        if (photoKey !in heads) heads[photoKey] = root.id
        db.transaction {
            q.insertCommit(root.id, cur.id, root.photoKey, 1L, DarkroomJson.encodeToString(root), root.timestampMs)
            upsertSessionRow(cur.copy(headCommitId = cur.headCommitId ?: root.id, headByPhoto = heads, updatedAtMs = System.currentTimeMillis()))
        }
        return root
    }

    @Synchronized
    fun addSingleCommit(
        sessionId: String,
        photoKey: String,
        label: String,
        settings: DevelopSettings,
        diffChips: List<ParamDiffChip>,
        snapshotPath: String?,
        author: String = "AI"
    ): DarkroomCommit? {
        val cur = loadSession(sessionId) ?: return null
        val commits = cur.commits
        val photoHead = cur.headByPhoto[photoKey] ?: commits.lastOrNull { it.photoKey == photoKey }?.id
        val isBranch = photoHead != null && commits.any { it.parentId == photoHead }
        val seq = maxOf(cur.nextCommitSeq, commits.count { !it.isOriginal && !it.isBatch } + 1)
        val prefix = if (author == "HUMAN") "手调" else "v"
        val code = if (isBranch) "$prefix${seq}b" else "$prefix$seq"
        val node = DarkroomCommit(
            shortCode = code,
            parentId = photoHead,
            photoKey = photoKey,
            label = label.trim().ifBlank { code }.take(12),
            author = author,
            isBranch = isBranch,
            isBatch = false,
            settings = settings,
            snapshotPath = snapshotPath,
            diffChips = diffChips
        )
        val oldSnaps = commits.mapNotNull { it.snapshotPath }.toSet()
        val heads = cur.headByPhoto.toMutableMap().apply { put(photoKey, node.id) }
        db.transaction {
            q.insertCommit(node.id, cur.id, node.photoKey, 0L, DarkroomJson.encodeToString(node), node.timestampMs)
            q.deleteOldNonRootCommitsKeepingLast(cur.id, cur.id, MAX_NON_ROOT_COMMITS.toLong())
            upsertSessionRow(
                cur.copy(
                    headCommitId = node.id,
                    headByPhoto = heads,
                    nextCommitSeq = seq + 1,
                    manualTweakNotes = if (author == "AI") cur.manualTweakNotes.takeLast(12) else cur.manualTweakNotes,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        val reloaded = loadSession(cur.id)
        val keptSnaps = reloaded?.commits.orEmpty().mapNotNull { it.snapshotPath }.toSet() + collectMessageSnapshots(cur.messages)
        (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
        return node
    }

    @Synchronized
    fun updateProjectMemory(sessionId: String, transform: (ProjectMemoryBrief) -> ProjectMemoryBrief): ChatProjectSession? =
        updateSession(sessionId) { cur -> cur.copy(memory = transform(cur.memory)) }

    @Synchronized
    fun toggleLockedDomain(sessionId: String, domainId: String): ChatProjectSession? =
        updateSession(sessionId) { cur ->
            val next = if (domainId in cur.lockedDomains) cur.lockedDomains - domainId else cur.lockedDomains + domainId
            cur.copy(lockedDomains = next)
        }

    @Synchronized
    fun setAgentMode(sessionId: String, mode: AgentMode): ChatProjectSession? =
        updateSession(sessionId) { cur -> cur.copy(agentMode = mode.id) }

    @Synchronized
    fun setDeepThinking(sessionId: String, enabled: Boolean): ChatProjectSession? =
        updateSession(sessionId) { cur -> cur.copy(deepThinking = enabled) }

    @Synchronized
    fun applyCompaction(sessionId: String, summary: String, compactedUpToSeq: Long, compactedCount: Int): ChatProjectSession? =
        updateSession(sessionId) { cur ->
            cur.copy(
                memory = cur.memory.copy(
                    rollingSummary = summary.trim().take(1800),
                    compactedMessageCount = compactedCount,
                    compactedUpToSeq = maxOf(cur.memory.compactedUpToSeq, compactedUpToSeq)
                )
            )
        }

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
        val batchNum = cur.commits.count { it.isBatch } + 1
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
        val oldSnaps = cur.commits.mapNotNull { it.snapshotPath }.toSet()
        db.transaction {
            q.insertCommit(node.id, cur.id, node.photoKey, 0L, DarkroomJson.encodeToString(node), node.timestampMs)
            q.deleteOldNonRootCommitsKeepingLast(cur.id, cur.id, MAX_NON_ROOT_COMMITS.toLong())
            upsertSessionRow(cur.copy(headCommitId = node.id, updatedAtMs = System.currentTimeMillis()))
        }
        val reloaded = loadSession(cur.id)
        val keptSnaps = reloaded?.commits.orEmpty().mapNotNull { it.snapshotPath }.toSet() + collectMessageSnapshots(cur.messages)
        (oldSnaps - keptSnaps).forEach(::deleteSnapshotIfOwned)
        return node
    }

    @Synchronized
    fun clearMessages(sessionId: String): ChatProjectSession? {
        val cur = loadSession(sessionId) ?: return null
        collectMessageSnapshots(cur.messages).forEach(::deleteSnapshotIfOwned)
        cur.commits.mapNotNull { it.snapshotPath }.forEach(::deleteSnapshotIfOwned)
        val updated = cur.copy(
            messages = emptyList(),
            commits = emptyList(),
            headCommitId = null,
            headByPhoto = emptyMap(),
            nextCommitSeq = 1,
            manualTweakNotes = emptyList(),
            memory = cur.memory.copy(compactedMessageCount = 0, compactedUpToSeq = 0L),
            updatedAtMs = System.currentTimeMillis()
        )
        saveSession(updated)
        return updated
    }

    @Synchronized
    fun deleteSession(sessionId: String) {
        val okId = safeId(sessionId) ?: return
        loadSession(okId)?.let { s ->
            collectMessageSnapshots(s.messages).forEach(::deleteSnapshotIfOwned)
            s.commits.mapNotNull { it.snapshotPath }.forEach(::deleteSnapshotIfOwned)
        }
        q.deleteSessionById(okId)
    }

    @Synchronized
    fun saveSnapshot(msgId: String, bmp: Bitmap): String? = runCatching {
        val okId = safeId(msgId) ?: return null
        snapsDir.mkdirs()
        val target = File(snapsDir, "$okId.jpg")
        AtomicFileIo.writeBytes(target, bmp.encodePreviewJpeg(maxDim = 560, quality = 84))
        target.absolutePath
    }.onFailure { System.err.println("[DarkroomChatStore] saveSnapshot failed: ${it.message}") }.getOrNull()

    companion object {
        private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,80}$")
        private const val MAX_MESSAGES_PER_SESSION = 80
        private const val MAX_NON_ROOT_COMMITS = 40
    }
}
