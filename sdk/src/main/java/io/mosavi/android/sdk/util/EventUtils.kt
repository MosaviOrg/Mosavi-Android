package io.mosavi.android.sdk.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.EventCompatible
import io.mosavi.android.sdk.model.dto.EventMatchMode
import io.mosavi.android.sdk.model.dto.Rule
import io.mosavi.android.sdk.nostr.model.Tag
import io.mosavi.android.sdk.nostr.model.TagType
import org.jetbrains.annotations.VisibleForTesting
import org.json.JSONArray
import org.json.JSONObject

object EventUtils {

    private val rules: EventCompatible by lazy {
        try {
            val jsonStr = loadJsFromAssets("event_rule")
            val key = MossSDK.platformDelegate.credential?.eventRule?.key
            if (jsonStr != null && key != null) {
                val res = EncryptUtils.aesGcmDecrypt(
                    key.toByteArray(),
                    jsonStr
                ).fromJson<EventCompatible>()
                res ?: throw Exception("Failed to parse event rules")
            } else if (jsonStr != null) {
                // Without a key the asset is plain JSON
                jsonStr.fromJson<EventCompatible>()
                    ?: throw Exception("Failed to parse event rules")
            } else {
                // Builds without the event_rule asset use empty rules, matching iOS's fallback config
                L.w("event_rule asset is missing, using empty event rules")
                EventCompatible(emptyList())
            }
        } catch (e: Exception) {
            throw Exception("Failed to load event rules from assets ${e.toString()}")
        }
    }

    private fun loadJsFromAssets(fileName: String): String? {
        return try {
            MossSDK.getContext().assets.open(fileName).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        }
    }

    fun getTagKeyValue(eventTags: String?, tagKey: String): String {
        if (eventTags.isNullOrBlank()) return ""
        return try {
            val arr = JSONArray(eventTags)
            for (i in 0 until arr.length()) {
                val inner = arr.optJSONArray(i)
                if (inner != null && inner.length() >= 2) {
                    val key = inner.optString(0)
                    if (key == tagKey) {
                        return inner.optString(1)
                    }
                }
            }
            ""
        } catch (e: Exception) {
            ""
        }
    }

    fun getIncompatible(tags: String?): Boolean {
        if (tags.isNullOrBlank()) return false
        return try {
            val versionStr = getTagKeyValue(tags, TagType.VERSION.value)
            if (versionStr.isBlank()) {
                false
            } else {
                compareVersion(MossSDK.appVersionName, versionStr) < 0
            }
        } catch (e: Exception) {
            L.e(e)
            false
        }
    }

    fun compareVersion(v1: String, v2: String): Int {
        val seg1 = v1.trim().split('.').map { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }
        val seg2 = v2.trim().split('.').map { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }
        val len = maxOf(seg1.size, seg2.size)
        for (i in 0 until len) {
            val a = if (i < seg1.size) seg1[i] else 0
            val b = if (i < seg2.size) seg2[i] else 0
            if (a != b) return if (a < b) -1 else 1
        }
        return 0
    }

    fun appendCompatibleTags(tags: List<Tag>, content: String): List<Tag> {
        return appendCompatibleTags(rules.rules, tags, content)
    }

    private fun appendCompatibleTags(
        rules: List<Rule>,
        tags: List<Tag>,
        content: String,
    ): List<Tag> {
        val result = tags.toMutableList()
        rules.forEach { i ->
            if (matchRule(i, result, content)) {
                result += listOf(
                    listOf(TagType.VERSION.value, i.version)
                )
                if (i.localization?.isNotEmpty() == true) {
                    result += listOf(
                        listOf(TagType.FALLBACK.value, i.localization)
                    )
                }
                return@forEach
            }
        }
        return result
    }

    @VisibleForTesting
    fun appendCompatibleTagsForTest(
        rules: List<Rule>,
        tags: List<Tag>,
        content: String,
    ): List<Tag> {
        return appendCompatibleTags(rules, tags, content)
    }

    /**
     * Checks whether a single rule matches
     * Different condition types are ANDed; how multiple values of the same type combine is decided by the matchMode field
     */
    private fun matchRule(rule: Rule, tags: List<Tag>, content: String): Boolean {
        return when (rule.matchMode) {
            EventMatchMode.OR.value -> matchRuleWithOr(rule, tags, content)
            EventMatchMode.AND.value -> matchRuleWithAnd(rule, tags, content)
            else -> false
        }
    }

    /**
     * Checks rules with OR logic (any element in the array matching is enough)
     */
    private fun matchRuleWithOr(
        rule: Rule,
        tags: List<Tag>,
        content: String
    ): Boolean {
        val conditions = rule.conditions
        var hasAnyCondition = false

        // Check the msg_type condition
        if (!conditions.msgType.isNullOrEmpty()) {
            hasAnyCondition = true
            val msgType = getMsgType(tags) ?: return false
            if (!conditions.msgType.contains(msgType)) return false
        }

        // Check the tags condition
        if (!conditions.tags.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.tags.any { hasTag(it, tags) }) return false
        }

        // Check the extra_fields condition
        if (!conditions.extraFields.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.extraFields.any { extraContains(it, tags) }) return false
        }

        // Check the content condition
        if (!conditions.content.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.content.any { content.contains(it) }) return false
        }

        return hasAnyCondition
    }

    /**
     * Checks rules with AND logic (every element in the array must match)
     */
    private fun matchRuleWithAnd(
        rule: Rule,
        tags: List<Tag>,
        content: String
    ): Boolean {
        val conditions = rule.conditions
        var hasAnyCondition = false

        // Check the msg_type condition
        if (!conditions.msgType.isNullOrEmpty()) {
            hasAnyCondition = true
            val msgType = getMsgType(tags) ?: return false
            if (!conditions.msgType.all { it == msgType }) return false
        }

        // Check the tags condition
        if (!conditions.tags.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.tags.all { hasTag(it, tags) }) return false
        }

        // Check the extra_fields condition
        if (!conditions.extraFields.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.extraFields.all { extraContains(it, tags) }) return false
        }

        // Check the content condition
        if (!conditions.content.isNullOrEmpty()) {
            hasAnyCondition = true
            if (!conditions.content.all { content.contains(it) }) return false
        }

        return hasAnyCondition
    }

    /**
     * Checks whether tags contain a tag with the given name
     */
    private fun hasTag(name: String, tags: List<Tag>): Boolean {
        return tags.any { it.getOrNull(0) == name }
    }

    /**
     * Gets the value of the msg_type tag
     * @return The msg_type value, or null if absent
     */
    private fun getMsgType(tags: List<Tag>): String? {
        return tags.firstOrNull { it.getOrNull(0) == TagType.MESSAGE_TYPE.value }
            ?.getOrNull(1)
    }

    /**
     * Checks whether the JSON of the extra tag contains the given field
     */
    private fun extraContains(field: String, tags: List<Tag>): Boolean {
        val extraValue = tags
            .firstOrNull { it.getOrNull(0) == TagType.MESSAGE_EXTRA_INFO.value }
            ?.getOrNull(1)
            ?: return false

        // The extra value is a JSON string
        return try {
            val json = JSONObject(extraValue)
            json.has(field)
        } catch (e: Exception) {
            false
        }
    }

}
