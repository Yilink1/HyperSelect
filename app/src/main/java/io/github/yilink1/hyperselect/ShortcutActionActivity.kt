package io.github.yilink1.hyperselect

import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.core.content.ContextCompat

/**
 * 快捷方式：长按应用图标时弹出的快捷方式列表。
 *
 * 与其它页面不同，条目不是 ResolveInfo 而是 ShortcutInfo，所以覆写 [loadItems] 直接构造列表项。
 * 枚举所需的桌面角色权限由 system_server 侧的钩子代查（详见 MainHook.hookLauncherShortcuts）。
 */
class ShortcutActionActivity : ManageListActivity() {

    override val screenTitle: String by lazy { getString(R.string.title_shortcut) }
    override val emptyText: String by lazy { getString(R.string.empty_no_shortcuts) }

    override fun queryTargets(pm: PackageManager): List<ResolveInfo> = emptyList()

    // 顺序由 ShortcutService 决定（同一应用的条目本来就相邻，桌面也按这个顺序渲染）。
    // 这里再按名称排序只会让同应用的条目散开、且与桌面不一致。
    override val sortByLabelWhenNoOrder: Boolean = false

    // 拖动无法影响桌面菜单的排序，保存了也不生效，直接关闭。
    override val supportsDragOrder: Boolean = false

    // 因此顶部提示只保留收纳说明，不再提「调整排序」。
    override val topHintRes: Int = R.string.manage_top_hint_swipe_only

    override fun blacklistOf(config: RuleConfig): Set<String> = config.shortcutBlacklist
    override fun orderOf(config: RuleConfig): List<String> = emptyList()
    override fun withRules(config: RuleConfig, blacklist: Set<String>, order: List<String>): RuleConfig =
        config.copy(shortcutBlacklist = blacklist)

    override fun loadItems(pm: PackageManager, blacklist: Set<String>): List<TextActionItem> {
        val launcherApps = getSystemService(LauncherApps::class.java) ?: return emptyList()
        val query = LauncherApps.ShortcutQuery().apply {
            setQueryFlags(
                // 未指定包名时必须带 FLAG_MATCH_ALL_PACKAGES（ShortcutQuery 里是 @hide 常量，
                // SDK 不暴露，取值 0x200），否则服务端只会返回默认桌面的那几条。
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    FLAG_MATCH_ALL_PACKAGES
            )
        }
        val shortcuts = runCatching {
            launcherApps.getShortcuts(query, Process.myUserHandle())
        }.onFailure {
            // 权限由 system_server 侧代查，失败时这里静默为空会很难排查。
            android.util.Log.w("HyperSelect", "getShortcuts failed: ${it.javaClass.simpleName} ${it.message}")
        }.getOrNull() ?: emptyList()
        if (shortcuts.isEmpty()) return emptyList()

        val fallbackIcon = ContextCompat.getDrawable(this, R.drawable.ic_shortcut)!!
        val appCache = HashMap<String, Pair<String, Drawable>>()

        return shortcuts.mapNotNull { info ->
            val pkg = info.`package` ?: return@mapNotNull null
            if (pkg == packageName) return@mapNotNull null

            val app = appCache.getOrPut(pkg) {
                runCatching {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    Pair(ai.loadLabel(pm).toString(), ai.loadIcon(pm))
                }.getOrNull() ?: Pair("", fallbackIcon)
            }
            val label = info.shortLabel?.toString()?.takeIf { it.isNotBlank() }
                ?: info.longLabel?.toString()?.takeIf { it.isNotBlank() }
                ?: info.id

            TextActionItem(
                label = label,
                packageName = pkg,
                componentName = shortcutKey(pkg, info.id),
                icon = runCatching {
                    launcherApps.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)
                }.getOrNull() ?: app.second,
                isEnabled = !blacklist.contains(shortcutKey(pkg, info.id)) && !blacklist.contains(pkg),
                appName = app.first
            )
        }
    }

    private fun shortcutKey(pkg: String, id: String): String = "$pkg/shortcut.$id"

    private companion object {
        /** LauncherApps.ShortcutQuery.FLAG_MATCH_ALL_PACKAGES，@hide，SDK 未暴露。 */
        const val FLAG_MATCH_ALL_PACKAGES = 0x00000200
    }
}
