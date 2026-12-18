package com.aponai.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.google.gson.JsonObject
import com.aponai.assistant.service.JoyaAccessibilityService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Implements the 6 accessibility-based screen control tools.
 */
class ScreenTools(private val inspector: ScreenInspector) {

    suspend fun inspectScreen(): JsonObject {
        val snap = inspector.captureNow()
        return inspector.toResultJson(snap)
    }

    suspend fun tap(
        number: Int,
        label: String,
        mode: String,
        userConfirmed: Boolean
    ): JsonObject {
        val resolution = resolveLiveElement(
            number = number,
            label = label,
            preferEditable = false,
            staleHint = "Screen changed before tapping. Read the updated elements and try again."
        )
        val target = when (resolution) {
            is ElementResolution.Matched -> resolution
            is ElementResolution.Error -> return resolution.json
        }

        if (BlockedApps.requiresConfirmationForTap(target.element.label, target.element.dialogContext) && !userConfirmed) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "needs_confirmation")
                addProperty(
                    "hint",
                    "Ask the user to confirm tapping \"${target.element.label}\" before passing user_confirmed=true."
                )
            }
        }

        val service = JoyaAccessibilityService.instance ?: return inspector.toResultJson(null)
        val isLongPress = mode.equals("long_press", ignoreCase = true)

        val nodeTapped = service.runOnInspectorThread { _ ->
            performNodeAction(target.element, isLongPress)
        } ?: false

        val performed = if (nodeTapped) {
            true
        } else {
            val gesture = buildTapGesture(target.element.bounds, isLongPress)
            dispatchGestureAndAwait(service, gesture)
        }

        if (!performed) {
            return inspector.toResultJson(
                target.current,
                error = "tap_failed",
                hint = "Could not tap \"${target.element.label}\"."
            )
        }

        val settled = inspector.settleAndCapture(target.current.signature)
        return inspector.toResultJson(settled, previousSignature = target.current.signature)
    }

    suspend fun typeText(
        number: Int,
        label: String,
        text: String,
        submit: Boolean,
        clearFirst: Boolean
    ): JsonObject {
        val resolution = resolveLiveElement(
            number = number,
            label = label,
            preferEditable = true,
            staleHint = "Screen changed before typing. Use the updated elements."
        )
        val target = when (resolution) {
            is ElementResolution.Matched -> resolution
            is ElementResolution.Error -> return resolution.json
        }

        if (BlockedApps.isBlockedTextInput(target.element.isPassword, target.element.label, text)) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "blocked_text")
                addProperty("hint", "Never type passwords, PINs, CVVs, or card numbers. Ask the user to type it.")
            }
        }

        val service = JoyaAccessibilityService.instance ?: return inspector.toResultJson(null)

        val immediateResult = service.runOnInspectorThread { svc ->
            val editNode = resolveEditableTarget(svc, target.element.node)
                ?: return@runOnInspectorThread TypeAttemptResult.NOT_EDITABLE
            if (setTextOnNode(editNode, target.element.label, text, submit, clearFirst)) {
                TypeAttemptResult.TYPED
            } else {
                TypeAttemptResult.FAILED
            }
        } ?: TypeAttemptResult.FAILED

        val typed = when (immediateResult) {
            TypeAttemptResult.TYPED -> true
            TypeAttemptResult.NOT_EDITABLE, TypeAttemptResult.FAILED -> {
                // Non-editable search/input bars often open a real EditText only after being tapped.
                val activated = (service.runOnInspectorThread { _ ->
                    performNodeAction(target.element, longPress = false)
                } ?: false) || dispatchGestureAndAwait(
                    service,
                    buildTapGesture(target.element.bounds, longPress = false)
                )
                if (!activated && immediateResult == TypeAttemptResult.NOT_EDITABLE) {
                    false
                } else {
                    delay(350)
                    service.runOnInspectorThread { svc ->
                        val focusedEdit = findFocusedOrEditableNode(svc, target.element.node)
                            ?: return@runOnInspectorThread false
                        setTextOnNode(focusedEdit, target.element.label, text, submit, clearFirst)
                    } ?: false
                }
            }
        }

        if (!typed) {
            return inspector.toResultJson(
                target.current,
                error = "type_failed",
                hint = "Field [${target.element.number}] could not accept text."
            )
        }

        val settled = inspector.settleAndCapture(target.current.signature)
        return inspector.toResultJson(settled, previousSignature = target.current.signature)
    }

    suspend fun scroll(direction: String, amount: String): JsonObject {
        val prevSnap = inspector.captureNow() ?: return inspector.toResultJson(null)
        val service = JoyaAccessibilityService.instance ?: return inspector.toResultJson(null)
        val dir = direction.lowercase().trim()
        if (dir !in setOf("up", "down", "left", "right")) {
            return inspector.toResultJson(
                prevSnap,
                error = "scroll_failed",
                hint = "Unsupported scroll direction: $direction."
            )
        }

        val nodeScrolled = service.runOnInspectorThread { _ ->
            val forward = dir == "down" || dir == "right"
            val action = if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            val orderedScrollables = prevSnap.scrollableNodes.sortedByDescending { node ->
                val r = Rect()
                node.getBoundsInScreen(r)
                r.width().toLong() * r.height().toLong()
            }
            orderedScrollables.any { it.performAction(action) }
        } ?: false

        val scrolled = if (nodeScrolled) {
            true
        } else {
            val gesture = buildScrollGesture(service, dir, amount)
            gesture != null && dispatchGestureAndAwait(service, gesture)
        }

        if (!scrolled) {
            return inspector.toResultJson(
                prevSnap,
                error = "scroll_failed",
                hint = "Nothing scrollable in direction $direction."
            )
        }

        val settled = inspector.settleAndCapture(prevSnap.signature)
        return inspector.toResultJson(settled, previousSignature = prevSnap.signature)
    }

    suspend fun pressKey(key: String): JsonObject {
        val prevSnap = inspector.captureNow()
        val service = JoyaAccessibilityService.instance ?: return inspector.toResultJson(null)
        val norm = key.lowercase().trim()

        val ok = service.runOnInspectorThread { svc ->
            when (norm) {
                "back" -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                "home" -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                "recents" -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                "notifications" -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                "quick_settings" -> svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                "enter" -> {
                    val focused = svc.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    if (focused != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    } else {
                        false
                    }
                }
                else -> false
            }
        } ?: false

        if (!ok) {
            return inspector.toResultJson(
                prevSnap,
                error = "unsupported_key",
                hint = "Could not press key $key."
            )
        }

        val settled = inspector.settleAndCapture(prevSnap?.signature)
        return inspector.toResultJson(settled, previousSignature = prevSnap?.signature)
    }

    suspend fun waitMs(ms: Long): JsonObject {
        val clamped = ms.coerceIn(200L, 3_000L)
        val prevSig = inspector.lastSnapshot?.signature
        delay(clamped)
        val snap = inspector.captureNow()
        return inspector.toResultJson(snap, previousSignature = prevSig)
    }

    private sealed interface ElementResolution {
        data class Matched(val element: InspectedElement, val current: ScreenSnapshot) : ElementResolution
        data class Error(val json: JsonObject) : ElementResolution
    }

    private enum class TypeAttemptResult {
        TYPED,
        NOT_EDITABLE,
        FAILED
    }

    private suspend fun resolveLiveElement(
        number: Int,
        label: String,
        preferEditable: Boolean,
        staleHint: String
    ): ElementResolution {
        val prevSnap = inspector.lastSnapshot
            ?: return ElementResolution.Error(
                inspector.toResultJson(
                    null,
                    error = "stale_screen",
                    hint = "Call inspect_screen first."
                )
            )

        val current = inspector.captureNow()
            ?: return ElementResolution.Error(inspector.toResultJson(null))

        val recentPool = (listOf(prevSnap) + inspector.recentSnapshots().asReversed())
            .distinctBy { it.signature }

        var matchedRefSnap: ScreenSnapshot? = null
        var prevElement: InspectedElement? = null
        var sawLabelMismatch: InspectedElement? = null

        for (snap in recentPool) {
            if (snap.packageName.isNotBlank() && current.packageName.isNotBlank() &&
                snap.packageName != current.packageName
            ) {
                continue
            }
            val candidate = snap.elements.firstOrNull { it.number == number } ?: continue
            if (ScreenInspector.labelsMatch(candidate.label, label)) {
                matchedRefSnap = snap
                prevElement = candidate
                break
            } else if (sawLabelMismatch == null && snap.signature == prevSnap.signature) {
                sawLabelMismatch = candidate
            }
        }

        if (prevElement == null || matchedRefSnap == null) {
            if (sawLabelMismatch != null) {
                return ElementResolution.Error(
                    inspector.toResultJson(
                        current,
                        error = "label_mismatch",
                        hint = "Element [$number] is \"${sawLabelMismatch.label}\", not \"$label\"."
                    )
                )
            }
            return ElementResolution.Error(
                inspector.toResultJson(
                    current,
                    error = "invalid_element",
                    hint = "Element [$number] does not exist on this screen."
                )
            )
        }

        if (current.signature == matchedRefSnap.signature) {
            val fresh = current.elements.firstOrNull {
                it.number == number && ScreenInspector.labelsMatch(it.label, label)
            } ?: prevElement
            return ElementResolution.Matched(fresh, current)
        }

        val candidates = current.elements.mapIndexed { idx, el ->
            ScreenInspector.ElementCandidate(
                index = idx,
                number = el.number,
                label = el.label,
                isEditable = el.isEditable,
                left = el.bounds.left,
                top = el.bounds.top,
                right = el.bounds.right,
                bottom = el.bounds.bottom
            )
        }
        val matchedIndex = ScreenInspector.resolveMatchingCandidateIndex(
            prevPackage = matchedRefSnap.packageName,
            currPackage = current.packageName,
            targetNumber = number,
            expectedLabel = label,
            prevCenterX = prevElement.bounds.centerX(),
            prevCenterY = prevElement.bounds.centerY(),
            candidates = candidates,
            preferEditable = preferEditable
        )
        if (matchedIndex < 0) {
            return ElementResolution.Error(
                inspector.toResultJson(
                    current,
                    error = "stale_screen",
                    hint = staleHint
                )
            )
        }
        return ElementResolution.Matched(current.elements[matchedIndex], current)
    }

    private fun performNodeAction(
        element: InspectedElement,
        longPress: Boolean
    ): Boolean {
        val action = if (longPress) {
            AccessibilityNodeInfo.ACTION_LONG_CLICK
        } else {
            AccessibilityNodeInfo.ACTION_CLICK
        }
        var current: AccessibilityNodeInfo? = element.node
        var depth = 0
        while (current != null && depth < MAX_CLICK_ANCESTOR_DEPTH) {
            val canAct = if (longPress) current.isLongClickable else current.isClickable
            if (canAct && current.isEnabled && current.performAction(action)) {
                return true
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun buildTapGesture(bounds: Rect, longPress: Boolean): GestureDescription {
        val path = Path().apply {
            moveTo(bounds.centerX().toFloat(), bounds.centerY().toFloat())
        }
        val duration = if (longPress) 650L else 60L
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        return GestureDescription.Builder().addStroke(stroke).build()
    }

    private fun buildScrollGesture(
        svc: JoyaAccessibilityService,
        dir: String,
        amount: String
    ): GestureDescription? {
        val dm = svc.resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val frac = when (amount.lowercase().trim()) {
            "short" -> 0.25f
            "long" -> 0.65f
            else -> 0.45f
        }
        val path = Path()
        when (dir) {
            "down" -> {
                path.moveTo(w * 0.5f, h * (0.5f + frac * 0.5f))
                path.lineTo(w * 0.5f, h * (0.5f - frac * 0.5f))
            }
            "up" -> {
                path.moveTo(w * 0.5f, h * (0.5f - frac * 0.5f))
                path.lineTo(w * 0.5f, h * (0.5f + frac * 0.5f))
            }
            "right" -> {
                path.moveTo(w * (0.5f + frac * 0.5f), h * 0.5f)
                path.lineTo(w * (0.5f - frac * 0.5f), h * 0.5f)
            }
            "left" -> {
                path.moveTo(w * (0.5f - frac * 0.5f), h * 0.5f)
                path.lineTo(w * (0.5f + frac * 0.5f), h * 0.5f)
            }
            else -> return null
        }
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
    }

    private suspend fun dispatchGestureAndAwait(
        svc: JoyaAccessibilityService,
        gesture: GestureDescription
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                deferred.complete(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                deferred.complete(false)
            }
        }
        val dispatched = svc.runOnInspectorThread { s ->
            s.dispatchGesture(gesture, callback, null)
        } ?: false
        if (!dispatched) return false
        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) { deferred.await() } ?: false
    }

    private fun resolveEditableTarget(
        svc: JoyaAccessibilityService,
        node: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {
        if (node.isEditable) return node
        findEditableChild(node)?.let { return it }
        val focused = svc.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            return focused
        }
        return null
    }

    private fun findFocusedOrEditableNode(
        svc: JoyaAccessibilityService,
        fallbackNode: AccessibilityNodeInfo
    ): AccessibilityNodeInfo? {
        val appRoot = svc.rootInActiveWindow ?: runCatching {
            svc.windows.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused && it.root != null
            }?.root
        }.getOrNull()
        val focused = appRoot?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        if (appRoot != null) {
            findEditableChild(appRoot)?.let { return it }
        }
        return if (fallbackNode.isEditable) fallbackNode else findEditableChild(fallbackNode)
    }

    private fun setTextOnNode(
        node: AccessibilityNodeInfo,
        elementLabel: String,
        text: String,
        submit: Boolean,
        clearFirst: Boolean
    ): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val existing = if (clearFirst) "" else node.text?.toString().orEmpty()
        val finalText = if (clearFirst || existing == elementLabel) text else text
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok && submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
    }

    private fun findEditableChild(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (child.isEditable && child.isVisibleToUser) return child
            val nested = findEditableChild(child)
            if (nested != null) return nested
        }
        return null
    }

    companion object {
        private const val MAX_CLICK_ANCESTOR_DEPTH = 8
        private const val GESTURE_TIMEOUT_MS = 2_000L
    }
}
