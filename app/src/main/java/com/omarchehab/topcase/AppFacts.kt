package com.omarchehab.topcase

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.icu.text.Transliterator
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import com.omarchehab.topcase.core.AppPurpose
import com.omarchehab.topcase.core.AppText
import org.xmlpull.v1.XmlPullParser

/**
 * What Android knows about what apps are for: their category, what they offer to open or do, their shortcuts. It
 * needs no permission and no more <queries>: an app that can be seen at all, as every one in the app list can,
 * shows all it declares.
 */
class AppFacts(private val context: Context) {

    private val pm = context.packageManager

    /** Package names by purpose. */
    private val able: Map<String, Set<String>> by lazy {
        val out = HashMap<String, MutableSet<String>>()
        fun add(purpose: String, found: () -> List<ResolveInfo>) {
            val names = runCatching(found).getOrDefault(emptyList()).mapNotNull { (it.activityInfo ?: it.serviceInfo ?: it.providerInfo)?.packageName }
            out.getOrPut(purpose) { HashSet() } += names
        }
        for ((purpose, intent) in acts()) add(purpose) { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }
        for ((purpose, action) in SERVICES) add(purpose) { pm.queryIntentServices(Intent(action), 0) }
        add(AppPurpose.FILES) { pm.queryIntentContentProviders(Intent("android.content.action.DOCUMENTS_PROVIDER"), 0) }
        out
    }

    fun of(app: AppCatalog.App): AppText {
        val name = app.id.substringBefore('/')
        val info = runCatching { pm.getApplicationInfo(name, PackageManager.GET_META_DATA) }.getOrNull()
        val purposes = able.filterValues { name in it }.keys + setOfNotNull(CATEGORIES[info?.category])
        // The launcher may show a shorter name than the app's own.
        val names = listOfNotNull(app.label, info?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() })
        val says = if (info == null) emptyList() else listOfNotNull(
            ApplicationInfo.getCategoryTitle(context, info.category)?.toString(),
            runCatching { info.loadDescription(pm)?.toString() }.getOrNull(),
        ) + shortcuts(app.id, info)
        return AppText(app.id, (names + names.mapNotNull(::latin)).distinct(), name, purposes, says)
    }

    /** The keys have only Latin letters. */
    private fun latin(name: String) = if (name.all { it.code < 128 }) null else runCatching { toLatin?.transliterate(name) }.getOrNull()
    private val toLatin by lazy { runCatching { Transliterator.getInstance("Any-Latin; Latin-ASCII") }.getOrNull() }

    /**
     * The fixed shortcuts a launcher shows for a held icon, e.g. "New message", and the standard names of what an
     * assistant may ask the app to do, e.g. "CREATE_TAXI_RESERVATION". Only launchers may ask for shortcuts, but
     * the file they come from is open like any other of the app's resources.
     */
    private fun shortcuts(id: String, info: ApplicationInfo): List<String> = runCatching {
        val activity = pm.getActivityInfo(ComponentName.unflattenFromString(id)!!, PackageManager.GET_META_DATA)
        val res = pm.getResourcesForApplication(info)
        val out = ArrayList<String>()
        fun read(xml: XmlPullParser?) {
            while (xml != null && xml.next() != XmlPullParser.END_DOCUMENT) if (xml.eventType == XmlPullParser.START_TAG) {
                for (i in 0 until xml.attributeCount) when (xml.getAttributeName(i)) {
                    "shortcutShortLabel", "shortcutLongLabel" -> xml.getAttributeValue(i).let { v ->
                        out += v.removePrefix("@").toIntOrNull()?.takeIf { v.startsWith("@") }?.let { runCatching { res.getString(it) }.getOrNull() } ?: v
                    }
                    "name", "intentName" -> xml.getAttributeValue(i).let { if (it.startsWith(ACTION)) out += it.removePrefix(ACTION).replace('_', ' ') }
                }
            }
        }
        activity.loadXmlMetaData(pm, "android.app.shortcuts")?.use { read(it) }
        info.loadXmlMetaData(pm, "com.google.android.actions")?.use { read(it) }
        out.distinct()
    }.getOrDefault(emptyList())

    private fun acts(): List<Pair<String, Intent>> {
        fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        fun open(type: String) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/1"), type)
        fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_$category")
        return listOf(
            AppPurpose.MAIL to Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")),
            AppPurpose.MAIL to main("EMAIL"),
            AppPurpose.MESSAGE to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            AppPurpose.MESSAGE to main("MESSAGING"),
            AppPurpose.CALL to Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
            AppPurpose.BROWSER to view("https://example.com").addCategory(Intent.CATEGORY_BROWSABLE),
            AppPurpose.BROWSER to main("BROWSER"),
            AppPurpose.MAP to view("geo:0,0"),
            AppPurpose.MAP to main("MAPS"),
            AppPurpose.CAMERA to Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            AppPurpose.CAMERA to Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            AppPurpose.PHOTO to open("image/jpeg"),
            AppPurpose.PHOTO to main("GALLERY"),
            AppPurpose.VIDEO to open("video/mp4"),
            AppPurpose.MUSIC to open("audio/mpeg"),
            AppPurpose.MUSIC to main("MUSIC"),
            AppPurpose.RECORD to Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION),
            AppPurpose.DOCUMENT to open("application/pdf"),
            AppPurpose.BOOK to open("application/epub+zip"),
            AppPurpose.CALENDAR to Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI),
            AppPurpose.CALENDAR to main("CALENDAR"),
            AppPurpose.CONTACTS to Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI),
            AppPurpose.CONTACTS to main("CONTACTS"),
            AppPurpose.CLOCK to Intent(AlarmClock.ACTION_SET_ALARM),
            AppPurpose.CLOCK to Intent(AlarmClock.ACTION_SHOW_ALARMS),
            AppPurpose.NOTES to Intent("android.intent.action.CREATE_NOTE"),
            AppPurpose.NOTES to Intent("com.google.android.gms.actions.CREATE_NOTE").setType("text/plain"),
            AppPurpose.CALCULATOR to main("CALCULATOR"),
            AppPurpose.FILES to main("FILES"),
            AppPurpose.FITNESS to main("FITNESS"),
            AppPurpose.WEATHER to main("WEATHER"),
            AppPurpose.STORE to view("market://details?id=${context.packageName}"),
            AppPurpose.STORE to main("MARKET"),
            AppPurpose.CODES to view("otpauth://totp/a?secret=a"),
            AppPurpose.TERMINAL to view("ssh://localhost"),
            AppPurpose.TRANSLATE to Intent(Intent.ACTION_TRANSLATE),
            AppPurpose.ASSISTANT to Intent(Intent.ACTION_ASSIST),
            AppPurpose.SETTINGS to Intent(Settings.ACTION_SETTINGS),
        )
    }

    private companion object {
        const val ACTION = "actions.intent."

        val SERVICES = listOf(
            AppPurpose.VPN to "android.net.VpnService",
            AppPurpose.PASSWORD to "android.service.autofill.AutofillService",
            AppPurpose.PASSWORD to "android.service.credentials.CredentialProviderService",
            AppPurpose.MUSIC to "android.media.browse.MediaBrowserService",
            AppPurpose.PAY to "android.nfc.cardemulation.action.HOST_APDU_SERVICE",
            AppPurpose.SMART_HOME to "android.service.controls.ControlsProviderService",
        )

        val CATEGORIES = mapOf(
            ApplicationInfo.CATEGORY_GAME to AppPurpose.GAME,
            ApplicationInfo.CATEGORY_AUDIO to AppPurpose.MUSIC,
            ApplicationInfo.CATEGORY_VIDEO to AppPurpose.VIDEO,
            ApplicationInfo.CATEGORY_IMAGE to AppPurpose.PHOTO,
            ApplicationInfo.CATEGORY_SOCIAL to AppPurpose.SOCIAL,
            ApplicationInfo.CATEGORY_NEWS to AppPurpose.NEWS,
            ApplicationInfo.CATEGORY_MAPS to AppPurpose.MAP,
        )
    }
}
