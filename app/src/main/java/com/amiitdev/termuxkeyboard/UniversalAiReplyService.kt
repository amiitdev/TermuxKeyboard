package com.amiitdev.termuxkeyboard

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Collections
import java.util.Locale

/**
 * Optional accessibility service used ONLY when the user taps UNIVERSAL AI REPLY.
 * It does not monitor events; it reads the current visible tree on demand.
 */
class UniversalAiReplyService : AccessibilityService() {

    data class Message(val text: String, val incoming: Boolean, val sender: String?)

    data class Conversation(
        val packageName: String,
        val messages: List<Message>,
        val lastIncoming: Message?
    )

    companion object {
        @Volatile
        var instance: UniversalAiReplyService? = null

        /** Replies we generated, so an old AI answer is never treated as a new message. */
        private val recentReplies =
            Collections.synchronizedList(mutableListOf<String>())

        fun rememberReply(text: String) {
            if (text.isBlank()) return
            synchronized(recentReplies) {
                recentReplies.add(text)
                while (recentReplies.size > 8) recentReplies.removeAt(0)
            }
        }

        private fun isOurReply(text: String): Boolean = synchronized(recentReplies) {
            recentReplies.any { it == text || (it.length > 40 && text.startsWith(it.take(40))) }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Deliberately empty: no continuous conversation monitoring.
    }

    override fun onInterrupt() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** One bounded scan of the currently visible UI. Safe to return null. */
    fun extractConversation(maxMessages: Int = 10): Conversation? {
        val root = rootInActiveWindow ?: return null
        val screenWidth = resources.displayMetrics.widthPixels
        val scrollables = ArrayList<AccessibilityNodeInfo>()
        var nodesSeen = 0
        collect(root, scrollables, 0, 24) { nodesSeen++ }
        if (nodesSeen > 1200) return null // custom/overloaded UI; stay conservative

        val containers = if (scrollables.isNotEmpty()) scrollables else listOf(root)
        val best = containers.maxByOrNull { countTextLeaves(it) } ?: root
        val texts = ArrayList<AccessibilityNodeInfo>()
        collectTextLeaves(best, texts, 0, 24)

        val messages = ArrayList<Message>()
        for (node in texts) {
            val text = node.text?.toString()?.trim().orEmpty()
                .ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }
            if (text.isEmpty() || text.length > 800 || isOurReply(text)) continue
            if (looksLikeNoise(text)) continue
            val desc = node.contentDescription?.toString().orEmpty().lowercase(Locale.ROOT)
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            val outgoingHint = desc.contains("you") || desc.contains("sent") ||
                desc.contains("outgoing") || desc.contains("self")
            val incomingHint = desc.contains("received") || desc.contains("incoming")
            val outgoing = when {
                incomingHint -> false
                outgoingHint -> true
                else -> bounds.centerX() > screenWidth * 0.64f
            }
            messages.add(Message(text, outgoing, findSender(node, text)))
        }
        if (messages.isEmpty()) return null

        val ordered = messages.takeLast(maxMessages)
        val lastIncoming = ordered.lastOrNull { !it.incoming }
        return Conversation(
            packageName = root.packageName?.toString().orEmpty(),
            messages = ordered,
            lastIncoming = lastIncoming
        )
    }

    private fun looksLikeNoise(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        return t in setOf("send", "reply", "typing...", "online", "delivered", "seen") ||
            text.all { it.isDigit() || it == ':' || it == ' ' }
    }

    private fun findSender(node: AccessibilityNodeInfo, body: String): String? {
        val parent = node.parent ?: return null
        for (i in 0 until parent.childCount) {
            val sibling = parent.getChild(i) ?: continue
            val candidate = sibling.text?.toString()?.trim().orEmpty()
            if (candidate.isEmpty() || candidate == body || candidate.length > 48) continue
            if (candidate.contains(' ')) continue // likely another sentence, not a name
            return candidate
        }
        return null
    }

    private fun countTextLeaves(node: AccessibilityNodeInfo): Int {
        var count = if (!node.text.isNullOrBlank()) 1 else 0
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            count += countTextLeaves(child)
            if (count > 200) return count
        }
        return count
    }

    private fun collect(
        node: AccessibilityNodeInfo,
        scrollables: MutableList<AccessibilityNodeInfo>,
        depth: Int,
        maxDepth: Int,
        onNode: () -> Unit
    ) {
        if (depth > maxDepth) return
        onNode()
        if (node.isScrollable) scrollables.add(node)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, scrollables, depth + 1, maxDepth, onNode)
        }
    }

    private fun collectTextLeaves(
        node: AccessibilityNodeInfo,
        out: MutableList<AccessibilityNodeInfo>,
        depth: Int,
        maxDepth: Int
    ) {
        if (depth > maxDepth || out.size >= 60) return
        val hasText = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
        val textChild = (0 until node.childCount).any { i ->
            val c = node.getChild(i)
            c != null && (!c.text.isNullOrBlank() || !c.contentDescription.isNullOrBlank())
        }
        if (hasText && !textChild) {
            out.add(node)
            return
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTextLeaves(child, out, depth + 1, maxDepth)
        }
    }
}
