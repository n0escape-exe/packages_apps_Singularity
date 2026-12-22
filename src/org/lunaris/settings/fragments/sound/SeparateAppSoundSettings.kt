/*
 * Copyright (C) 2026 Lunaris
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.settings.fragments.sound

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import java.util.concurrent.Executors

/** Selects the apps that keep playing on the speaker while a game plays to Bluetooth. */
@SearchIndexable
class SeparateAppSoundSettings : SettingsPreferenceFragment() {

    private data class AppEntry(val packageName: String, val label: String, val icon: Drawable)

    private lateinit var appsCategory: PreferenceCategory
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.separate_app_sound_settings)
        appsCategory = findPreference(KEY_APPS_CATEGORY)!!
        loadApps()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun loadApps() {
        val pm = requireContext().packageManager
        val selected = readSelected()
        executor.execute {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm
                .queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .map { AppEntry(it.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .sortedWith(
                    compareByDescending<AppEntry> { it.packageName in selected }
                        .thenBy { it.label.lowercase() }
                )
            mainHandler.post { if (isAdded) showApps(apps, selected) }
        }
    }

    private fun showApps(apps: List<AppEntry>, selected: Set<String>) {
        appsCategory.removeAll()
        apps.forEach { app ->
            appsCategory.addPreference(SwitchPreferenceCompat(requireContext()).apply {
                key = "$KEY_APP_PREFIX${app.packageName}"
                title = app.label
                icon = app.icon
                isPersistent = false
                isChecked = app.packageName in selected
                setOnPreferenceChangeListener { _, checked ->
                    val current = readSelected()
                    saveSelected(
                        if (checked as Boolean) current + app.packageName
                        else current - app.packageName
                    )
                }
            })
        }
    }

    private fun readSelected(): Set<String> =
        Settings.Secure.getStringForUser(
            requireContext().contentResolver,
            Settings.Secure.SEPARATE_APP_SOUND_APPS,
            UserHandle.USER_CURRENT,
        ).orEmpty().split(':').filter(String::isNotEmpty).toSet()

    private fun saveSelected(packages: Set<String>): Boolean =
        Settings.Secure.putStringForUser(
            requireContext().contentResolver,
            Settings.Secure.SEPARATE_APP_SOUND_APPS,
            packages.sorted().joinToString(":"),
            UserHandle.USER_CURRENT,
        )

    override fun getMetricsCategory() = MetricsEvent.LUNARIS

    companion object {
        private const val KEY_APPS_CATEGORY = "separate_app_sound_apps_category"
        private const val KEY_APP_PREFIX = "speaker_"

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER =
            BaseSearchIndexProvider(R.xml.separate_app_sound_settings)
    }
}
