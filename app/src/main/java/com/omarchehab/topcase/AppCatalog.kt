package com.omarchehab.topcase

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import java.text.Collator
import kotlin.concurrent.thread

/** The phone's apps, as its launcher would list them. */
class AppCatalog(private val context: Context) {

    class App(val id: String, val label: String, val icon: Drawable)

    var apps: List<App> = emptyList()
        private set

    /** Reads the list in the background, keeping icons it already has. [onChanged] runs if it differs. */
    fun refresh(onChanged: () -> Unit) {
        val known = apps.associateBy { it.id }
        thread(name = "topcase-apps") {
            val pm = context.packageManager
            val found = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    .map { r ->
                        val id = ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToShortString()
                        known[id] ?: App(id, r.loadLabel(pm).toString(), r.loadIcon(pm))
                    }
                    .distinctBy { it.id }
                    .sortedWith { a, b -> Collator.getInstance().compare(a.label, b.label) }
            }.getOrDefault(emptyList())
            Handler(Looper.getMainLooper()).post {
                if (found.map { it.id } == apps.map { it.id }) return@post
                apps = found
                onChanged()
            }
        }
    }
}
