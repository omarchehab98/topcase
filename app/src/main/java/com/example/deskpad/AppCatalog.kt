package com.example.deskpad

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
        thread(name = "deskpad-apps") {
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

    /** The phone's default apps for everyday things, to start the Dock with. */
    fun everyday(): List<String> = listOf(
        Intent.CATEGORY_APP_BROWSER, Intent.CATEGORY_APP_EMAIL, Intent.CATEGORY_APP_MESSAGING,
        Intent.CATEGORY_APP_CALENDAR, Intent.CATEGORY_APP_FILES,
    ).mapNotNull { category ->
        val pkg = context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
            ?.activityInfo?.packageName
        apps.firstOrNull { ComponentName.unflattenFromString(it.id)?.packageName == pkg }?.id
    }.distinct()
}
