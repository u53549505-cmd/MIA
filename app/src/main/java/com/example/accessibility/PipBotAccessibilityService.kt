package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.actions.ActionResult
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional user-enabled AccessibilityService that gives PipBot awareness of visible screen
 * text and the ability to tap labeled elements, scroll, or trigger global Back/Home/Recents.
 */
class PipBotAccessibilityService : AccessibilityService() {

  override fun onServiceConnected() {
    super.onServiceConnected()
    serviceRef = WeakReference(this)
    _isConnected.value = true
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // On-demand traversal when requested by user/AI; no background event scraping.
  }

  override fun onInterrupt() {
    _isConnected.value = false
  }

  override fun onDestroy() {
    if (serviceRef?.get() === this) {
      serviceRef = null
    }
    _isConnected.value = false
    super.onDestroy()
  }

  fun readScreenSummary(): ActionResult {
    val root =
      rootInActiveWindow
        ?: return ActionResult(
          false,
          "No active screen window is currently readable by Accessibility.",
        )

    val appPkg = root.packageName?.toString()?.substringAfterLast('.') ?: "screen"
    val items = linkedSetOf<String>()
    collectVisibleLabels(root, items, maxItems = 35)

    return if (items.isEmpty()) {
      ActionResult(true, "On screen ($appPkg): no readable text labels found.")
    } else {
      val joined = items.joinToString(" | ")
      ActionResult(true, "On screen ($appPkg): $joined")
    }
  }

  fun tapNodeByText(labelQuery: String): ActionResult {
    val query = labelQuery.trim().lowercase()
    if (query.isEmpty()) {
      return ActionResult(false, "Tell me which on-screen button or text to tap.")
    }
    val root =
      rootInActiveWindow
        ?: return ActionResult(false, "Cannot access the current screen right now.")

    val target = findMatchingNode(root, query)
      ?: return ActionResult(false, "Couldn't find \"$labelQuery\" on the current screen.")

    val clicked = performClickUpTree(target)
    return if (clicked) {
      ActionResult(true, "Tapped \"$labelQuery\" on screen.")
    } else {
      ActionResult(false, "Found \"$labelQuery\", but it didn't accept a tap.")
    }
  }

  fun scrollScreen(forward: Boolean): ActionResult {
    val root =
      rootInActiveWindow
        ?: return ActionResult(false, "Cannot access the current screen right now.")

    val scrollable = findScrollableNode(root)
      ?: return ActionResult(false, "No scrollable list or page found on this screen.")

    val action =
      if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
      else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD

    return if (scrollable.performAction(action)) {
      ActionResult(true, if (forward) "Scrolled down." else "Scrolled up.")
    } else {
      ActionResult(false, if (forward) "Already at the bottom." else "Already at the top.")
    }
  }

  fun performGlobalNav(actionName: String): ActionResult {
    val key = actionName.trim().lowercase()
    val code =
      when {
        key.contains("back") -> GLOBAL_ACTION_BACK
        key.contains("home") -> GLOBAL_ACTION_HOME
        key.contains("recent") || key.contains("overview") -> GLOBAL_ACTION_RECENTS
        key.contains("notif") -> GLOBAL_ACTION_NOTIFICATIONS
        key.contains("quick") -> GLOBAL_ACTION_QUICK_SETTINGS
        else -> return ActionResult(false, "Unknown navigation action: $actionName")
      }
    val ok = performGlobalAction(code)
    return if (ok) {
      ActionResult(true, "Performed $key action.")
    } else {
      ActionResult(false, "System declined $key action.")
    }
  }

  private fun collectVisibleLabels(
    node: AccessibilityNodeInfo,
    out: MutableSet<String>,
    maxItems: Int,
  ) {
    if (out.size >= maxItems) return
    val label =
      (node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() })
    if (label != null) {
      val suffix = if (node.isClickable) " [tap]" else ""
      out += "${label.take(48)}$suffix"
    }
    for (i in 0 until node.childCount) {
      if (out.size >= maxItems) break
      val child = node.getChild(i) ?: continue
      collectVisibleLabels(child, out, maxItems)
    }
  }

  private fun findMatchingNode(node: AccessibilityNodeInfo, queryLower: String): AccessibilityNodeInfo? {
    val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
    val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
    if ((text.isNotEmpty() && (text == queryLower || text.contains(queryLower))) ||
      (desc.isNotEmpty() && (desc == queryLower || desc.contains(queryLower)))
    ) {
      return node
    }
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val match = findMatchingNode(child, queryLower)
      if (match != null) return match
    }
    return null
  }

  private fun performClickUpTree(startNode: AccessibilityNodeInfo): Boolean {
    var current: AccessibilityNodeInfo? = startNode
    var depth = 0
    while (current != null && depth < 6) {
      if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
        return true
      }
      current = current.parent
      depth++
    }
    return startNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  private fun findScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    if (node.isScrollable) return node
    for (i in 0 until node.childCount) {
      val child = node.getChild(i) ?: continue
      val found = findScrollableNode(child)
      if (found != null) return found
    }
    return null
  }

  companion object {
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    @Volatile private var serviceRef: WeakReference<PipBotAccessibilityService>? = null

    fun activeInstance(): PipBotAccessibilityService? = serviceRef?.get()

    fun isEnabledInSettings(context: Context): Boolean {
      if (_isConnected.value && activeInstance() != null) return true
      val expected = ComponentName(context, PipBotAccessibilityService::class.java).flattenToString()
      val enabledServices =
        Settings.Secure.getString(
          context.contentResolver,
          Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
      val splitter = TextUtils.SimpleStringSplitter(':')
      splitter.setString(enabledServices)
      while (splitter.hasNext()) {
        if (splitter.next().equals(expected, ignoreCase = true)) {
          return true
        }
      }
      return false
    }
  }
}
