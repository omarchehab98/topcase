package com.omarchehab.topcase

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.os.Build
import android.view.inputmethod.EditorInfo
import android.annotation.TargetApi

/** Tells when a field has got the keys. Not what is in it. */
@TargetApi(Build.VERSION_CODES.TIRAMISU)
class FieldWatch(service: AccessibilityService, private val onField: (app: String?) -> Unit) : InputMethod(service) {
    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) onField(attribute.packageName)
    }
}
