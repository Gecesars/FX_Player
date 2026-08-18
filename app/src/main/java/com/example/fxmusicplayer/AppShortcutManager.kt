package com.example.fxmusicplayer

import android.app.Activity
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon

internal object AppShortcutManager {
    const val ACTION_OPEN_SEARCH = "com.example.fxmusicplayer.action.OPEN_SEARCH"
    private const val PINNED_SHORTCUT_ID = "open_fx_music"

    fun isPinningSupported(activity: Activity): Boolean =
        activity.getSystemService(ShortcutManager::class.java)
            ?.isRequestPinShortcutSupported == true

    fun isPinned(activity: Activity): Boolean =
        activity.getSystemService(ShortcutManager::class.java)
            ?.pinnedShortcuts
            ?.any { it.id == PINNED_SHORTCUT_ID } == true

    fun refreshPinnedShortcut(activity: Activity) {
        val manager = activity.getSystemService(ShortcutManager::class.java) ?: return
        if (isPinned(activity)) manager.updateShortcuts(listOf(buildPinnedShortcut(activity)))
    }

    fun requestPinnedShortcut(activity: Activity): Boolean {
        val manager = activity.getSystemService(ShortcutManager::class.java) ?: return false
        if (!manager.isRequestPinShortcutSupported) return false
        if (isPinned(activity)) return true

        return manager.requestPinShortcut(buildPinnedShortcut(activity), null)
    }

    private fun buildPinnedShortcut(activity: Activity): ShortcutInfo {
        val launchIntent = Intent(activity, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return ShortcutInfo.Builder(activity, PINNED_SHORTCUT_ID)
            .setShortLabel("Minha Música")
            .setLongLabel("Minha Música")
            .setIcon(Icon.createWithResource(activity, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
    }
}
