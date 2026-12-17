package io.mosavi.android.base.manager

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.mosavi.android.base.data.BurnRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.TaskStatus
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.req.BurnOpen
import io.mosavi.android.sdk.model.req.BurnOpenReq
import io.mosavi.android.sdk.model.req.BurnStatusReq
import io.mosavi.android.sdk.model.res.BurnCountdownMessage
import io.mosavi.android.sdk.model.res.BurnDataRes
import io.mosavi.android.sdk.model.res.BurnResStatus
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Handles countdown messages globally
 */
object BurnCountdownManager {

    private const val DEFAULT_INTERVALS = 3_000L
    private const val CONVERSATION_INTERVALS = 1_000L
    private const val TASK_RETRY_MIN_DELAY = 5_000L
    private const val TASK_RETRY_MAX_DELAY = 300_000L

    /**
     * Self-destructing messages
     * key: message id
     * value: self-destructing message
     */
    private val burnMessageMap = ConcurrentHashMap<String, BurnCountdownMessage>()
    private var scope: CoroutineScope? = null
    private var intervals = DEFAULT_INTERVALS
    private val listeners = ConcurrentHashMap<String, OnBurnCountdownListener>()
    private val dbSubId = UUID.randomUUID().toString()
    private val events = ConcurrentLinkedDeque<BurnOpen>()

    // ponytail: global backoff, not per task; open failures are mostly global causes like network / rate limiting -- switch to per-task backoff if needed
    @Volatile
    private var taskRetryDelay = TASK_RETRY_MIN_DELAY
    @Volatile
    private var nextTaskRetryAt = 0L

    fun init() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {

            override fun onResume(owner: LifecycleOwner) {
                super.onResume(owner)
                UserManager.getCurrentUserProfile()?.let {
                    if (it.isLoginSuccess) {
                        start()
                    }
                }
            }

            override fun onPause(owner: LifecycleOwner) {
                super.onPause(owner)
                stop()
            }
        })
    }

    /**
     * Sets the countdown listener for self-destructing messages in the current room, used to update the UI
     * @param chatId room id
     * @param listener countdown listener
     */
    fun setCountdownListener(chatId: String, listener: OnBurnCountdownListener) {
        intervals = CONVERSATION_INTERVALS
        listeners[chatId] = listener
    }

    /**
     * Adds a countdown message to watch
     */
    fun addBurnMessages(messages: List<BurnCountdownMessage>, isUpload: Boolean) {
        val checkMessages = mutableListOf<BurnCountdownMessage>()
        val timestamp = MossSDK.getTimestamp()
        for (msg in messages) {
            var ba = msg.burnAt
            var checkTime = false
            ba = if (ba <= msg.ttl) {
                checkTime = true
                ba + timestamp
            } else {
                ba
            }
            val m = msg.copy(burnAt = ba)
            if (!burnMessageMap.containsKey(m.msgId) && checkTime) {
                checkMessages.add(m)
            }
            val o = burnMessageMap[m.msgId]
            if (o != null) {
                if (m.burnAt < o.burnAt) {
                    burnMessageMap.replace(m.msgId, m)
                }
            } else {
                burnMessageMap[m.msgId] = m
            }
        }
        if (scope == null) {
            start()
        }
        scope?.launch {
            if (checkMessages.isNotEmpty()) {
                val msg = checkMessages.distinctBy { it.msgId }
                val extensions =
                    GroupMessageExtensionRepo.instance.queryAllByRumorId(msg.map { it.msgId })
                        ?.associate { it.rumorId to it.giftWrapperId }
                val es =
                    msg.map { i -> BurnOpen(extensions?.get(i.msgId) ?: i.msgId, i.burnAt) }
                        .filter { it.id.isNotEmpty() }
                events.addAll(es)
                val results = mutableListOf<BurnDataRes>()
                for (event in es) {
                    results.add(BurnDataRes(event.id, BurnResStatus.READ.value, event.burnAt))
                }
                updateMessageMap(results)
            }
            if (isUpload) {
                // Atomically drain the queue: when multiple coroutines enter concurrently each event is reported by only one, avoiding duplicate opens
                generateSequence { events.pollFirst() }.toList().chunked(100).forEach { es ->
                    val req = BurnOpenReq(es)
                    BurnRepository.burnOpen(req).catchApiHttpException {
                        val json = req.toJson()
                        if (TasksRepo.instance.queryAll(TaskType.BURN_OPEN)?.any { it.params == json } == true) {
                            return@catchApiHttpException
                        }
                        TasksRepo.instance.create(Tasks().apply {
                            type = TaskType.BURN_OPEN.type
                            status = TaskStatus.PENDING.status
                            params = json
                            createdAt = System.currentTimeMillis()
                        })
                    }.collect {
                        // A successful report means the network is back; reset the backoff so the backlog is resent soon
                        nextTaskRetryAt = 0L
                        taskRetryDelay = TASK_RETRY_MIN_DELAY
                        updateMessageMap(it.results)
                    }
                }
            }
        }
    }

    private fun updateMessageMap(res: List<BurnDataRes>) {
        val results = updateConversationDB(res)
        results.forEach { item ->
            if (item.state == BurnResStatus.READ.value) {
                if (burnMessageMap.containsKey(item.id)) {
                    item.burnAt?.let { at ->
                        val o = burnMessageMap[item.id]
                        val ot = o?.burnAt
                        if (at < (ot ?: 0)) {
                            if (o != null) {
                                val n = o.copy(burnAt = at)
                                burnMessageMap.replace(item.id, n)
                            }
                        }
                    }
                }
            } else if (item.state == BurnResStatus.EXPIRED.value) {
                burnMessageMap.remove(item.id)
            }
        }
    }

    fun syncBurnState(isGroup: Boolean, ids: List<String>?, cb: (List<BurnDataRes>) -> Unit) {
        if (scope == null) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        scope?.launch {
            ids?.let {
                ids.chunked(20).forEach { ids ->
                    val events = if (isGroup) {
                        GroupMessageExtensionRepo.instance.queryAllByRumorId(ids)
                            ?.mapNotNull { it.giftWrapperId }
                    } else {
                        ids.toMutableList()
                    }
                    if (!events.isNullOrEmpty()) {
                        BurnRepository.burnStatus(BurnStatusReq(events)).catchApiHttpException {
                        }.collect {
                            cb.invoke(updateConversationDB(it.results))
                        }
                    }
                }
            }
        }
    }

    /**
     * Called when an account logs in
     *
     * Clears expired messages
     * Starts the countdown scan of self-destructing messages and refreshes data added by pages
     */
    fun start() {
        L.d { "start burn countdown job" }
        scope?.cancel()
        scope = CoroutineScope(Dispatchers.IO)
        scope?.launch {
            try {
                if (!isActive) return@launch
                intervalsCheck()
            } catch (e: Exception) {
                L.e(e.stackTraceToString())
            }
        }
    }

    private suspend fun intervalsCheck() {
        L.d { "intervals $intervals burnMessageMap size: ${burnMessageMap.size} listeners size: ${listeners.size}" }
        val deleteMessages = mutableListOf<String>()
        burnMessageMap.forEach { (k, v) ->
            val n = v.copy(time = v.time + intervals / 1000)
            burnMessageMap.replace(k, n)
            if (n.time >= n.burnAt) {
                L.d { "burn countdown delete message: ${n.toJson()}" }
                deleteMessages.add(k)
                ConversationRepo.instance.deleteBySoft(k)
            }
            listeners[n.chatId]?.onBurnCountdown(n)
        }
        deleteMessages.forEach {
            burnMessageMap.remove(it)
        }
        ConversationRepo.instance.updateBurnMessagesState()
        tryTasks()
        if (intervals > 0) {
            delay(intervals)
            intervalsCheck()
        }
    }

    private suspend fun tryTasks() {
        if (System.currentTimeMillis() < nextTaskRetryAt) return
        // Tasks with identical params (duplicated by concurrent writes in older versions) are merged into one request and the whole group is deleted on success;
        // failures don't stop the loop, so one always-failing task can't block the rest; if anything failed this round, back off overall
        val groups = TasksRepo.instance.queryAll(TaskType.BURN_OPEN)?.groupBy { it.params } ?: return
        var failed = false
        for ((params, tasks) in groups) {
            val req = params?.fromJson<BurnOpenReq>()
            if (req == null) {
                tasks.forEach { TasksRepo.instance.delete(it.id) }
                continue
            }
            BurnRepository.burnOpen(req).catchApiHttpException { e ->
                L.w("burn open task failed, code: ${e.code}")
                failed = true
            }.collect {
                tasks.forEach { TasksRepo.instance.delete(it.id) }
                updateMessageMap(it.results)
            }
        }
        if (failed) {
            nextTaskRetryAt = System.currentTimeMillis() + taskRetryDelay
            taskRetryDelay = (taskRetryDelay * 2).coerceAtMost(TASK_RETRY_MAX_DELAY)
        } else {
            taskRetryDelay = TASK_RETRY_MIN_DELAY
        }
    }

    /**
     * Called when leaving the chat page
     */
    fun releaseChat(chatId: String) {
        intervals = DEFAULT_INTERVALS
        listeners.remove(chatId)
        val deleteMessages = mutableListOf<String>()
        burnMessageMap.forEach { k, v ->
            if (v.chatId == chatId) {
                deleteMessages.add(k)
            }
        }
        deleteMessages.forEach {
            burnMessageMap.remove(it)
        }
    }

    /**
     * Called when going to the background
     */
    private fun stop() {
        L.d { "stop burn countdown job" }
        scope?.cancel()
        scope = null
        ConversationRoomMetadataRepo.instance.observer.removeObserver(dbSubId)
    }

    /**
     * Called on logout
     */
    fun stopAndClear() {
        burnMessageMap.clear()
        listeners.clear()
        stop()
    }

    private fun updateConversationDB(res: List<BurnDataRes>): List<BurnDataRes> {
        val extensions =
            GroupMessageExtensionRepo.instance.queryAllByGiftWrapperId(res.map { it.id })
                ?.associate { it.giftWrapperId to it.rumorId }
        res.forEachIndexed { i, item ->
            val rumorId = extensions?.get(item.id)
            if (rumorId?.isNotEmpty() == true) {
                res[i].id = rumorId
            }
        }
        ConversationRepo.instance.updateByBatchBurnAt(res)
        return res
    }

}

interface OnBurnCountdownListener {
    fun onBurnCountdown(msg: BurnCountdownMessage)
}