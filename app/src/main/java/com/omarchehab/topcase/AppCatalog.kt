package com.omarchehab.topcase

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import com.omarchehab.topcase.core.AppSearch
import com.omarchehab.topcase.core.AppText
import java.text.Collator
import kotlin.concurrent.thread

/** The phone's apps, as its launcher would list them. One for the process, so what the service read is there when Topcase opens. */
class AppCatalog private constructor(private val context: Context) {

    /** [picture]: its icon, drawn ahead. Android's own are drawn in layers, which held up the phone for a whole list of them. */
    class App(val id: String, val label: String, private val picture: Bitmap, private val resources: Resources) {
        /** One for each view that shows it: a drawable answers to a single view. */
        val icon: Drawable get() = BitmapDrawable(resources, picture)
    }

    private fun draw(icon: Drawable): Bitmap {
        val size = (ICON_DP * context.resources.displayMetrics.density).toInt()
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            icon.setBounds(0, 0, size, size)
            icon.draw(Canvas(it))
        }
    }

    var apps: List<App> = emptyList()
        private set

    /** Those on the Dock, read ahead of [apps]. */
    private var early = emptyMap<String, App>()

    fun app(id: String): App? = byId[id] ?: early[id]
    private var byId = emptyMap<String, App>()

    /** Runs when [apps], or the first few of them, have changed. */
    var onChanged: () -> Unit = {}

    /** Finds [apps]. By name at first, and by what they are for a moment later. */
    var search = AppSearch(emptyList())
        private set
    private var texts = emptyMap<String, AppText>()

    /** Reads the list in the background, keeping icons it already has. The first time, those of [first] come first. */
    fun refresh(first: List<String> = emptyList()) {
        val known = byId
        val knownTexts = texts
        thread(name = "topcase-apps") {
            val pm = context.packageManager
            val main = Handler(Looper.getMainLooper())
            val ahead = if (known.isNotEmpty()) emptyMap() else first.mapNotNull { id ->
                runCatching {
                    val a = pm.getActivityInfo(ComponentName.unflattenFromString(id)!!, 0)
                    App(id, a.loadLabel(pm).toString(), draw(a.loadIcon(pm)), context.resources)
                }.getOrNull()
            }.associateBy { it.id }
            if (ahead.isNotEmpty()) main.post { if (apps.isEmpty()) { early = ahead; onChanged() } }
            val found = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    .map { r ->
                        val id = ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToShortString()
                        known[id] ?: ahead[id] ?: App(id, r.loadLabel(pm).toString(), draw(r.loadIcon(pm)), context.resources)
                    }
                    .distinctBy { it.id }
                    .sortedWith { a, b -> Collator.getInstance().compare(a.label, b.label) }
            }.getOrDefault(emptyList())
            val same = found.map { it.id } == known.keys.toList()
            if (same && found.all { it.id in knownTexts }) return@thread
            val names = AppSearch(found.map { knownTexts[it.id] ?: AppText(it.id, listOf(it.label), it.id.substringBefore('/')) })
            main.post {
                if (found.map { it.id } == apps.map { it.id }) return@post
                apps = found; byId = found.associateBy { it.id }; early = emptyMap()
                search = names
                onChanged()
            }
            val facts = AppFacts(context)
            val read = found.associate { it.id to (knownTexts[it.id] ?: facts.of(it)) }
            val all = AppSearch(read.values.toList())
            main.post { if (apps.map { it.id } == found.map { it.id }) { texts = read; search = all } }
        }
    }

    companion object {
        private const val ICON_DP = 60 // a little more than they are shown at, for one that is lifted
        @SuppressLint("StaticFieldLeak") // the application's context
        private var shared: AppCatalog? = null

        fun of(context: Context): AppCatalog = context.applicationContext.let { app ->
            shared?.takeIf { it.context === app } ?: AppCatalog(app).also { shared = it }
        }
    }
}
