package com.omarchehab.topcase

import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.omarchehab.topcase.core.WindowPicker

/** The window the keys belong to: the one with input focus, or else the one in front. Title bars aren't it. */
fun List<AccessibilityWindowInfo>.inUse(): AccessibilityWindowInfo? = firstOrNull { it.isFocused }
    ?: firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.root?.packageName != WindowPicker.SYSTEM_UI }

/** What has focus there. Each window remembers its own, so looking in all of them finds the field of an app left behind. */
fun List<AccessibilityWindowInfo>.focusInUse(): AccessibilityNodeInfo? = inUse()?.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
