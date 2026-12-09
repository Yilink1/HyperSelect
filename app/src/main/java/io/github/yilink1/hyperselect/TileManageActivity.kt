package io.github.yilink1.hyperselect

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/** 磁贴管理：搜索、一键添加至控制中心与收纳快捷设置磁贴。 */
class TileManageActivity : ManageListActivity() {

    override val screenTitle: String by lazy { getString(R.string.title_tile_manage) }
    override val emptyText: String by lazy { getString(R.string.empty_no_apps_available_tile) }
    override val sortByLabelWhenNoOrder = true
    override val enablePinnedSection = false
    override val isTileMode = true

    private val activeTilesSet = HashSet<String>()

    @Suppress("DEPRECATION")
    override fun queryTargets(pm: PackageManager): List<ResolveInfo> {
        val intent = Intent("android.service.quicksettings.action.QS_TILE")
        val services = pm.queryIntentServices(intent, PackageManager.MATCH_ALL)

        val rawTiles = TileBackupActions.readCurrentTiles(this).orEmpty()
        activeTilesSet.clear()
        activeTilesSet.addAll(parseActiveTiles(rawTiles))

        return services
    }

    override fun onResume() {
        super.onResume()
        if (!isListLoaded()) return
        runInBackground {
            val freshSet = parseActiveTiles(TileBackupActions.readCurrentTiles(this).orEmpty())
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                activeTilesSet.clear()
                activeTilesSet.addAll(freshSet)
                updateLoadedItems { item ->
                    item.isTileAdded = item.components.any { comp ->
                        val cn = ComponentName.unflattenFromString(comp)
                        if (cn != null) isTileActive(cn.packageName, cn.className, comp)
                        else activeTilesSet.contains(comp)
                    }
                }
            }
        }
    }

    private fun parseActiveTiles(rawTiles: String): HashSet<String> {
        val result = HashSet<String>()
        val activeTiles = rawTiles.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        for (spec in activeTiles) {
            if (spec.startsWith("custom(") && spec.endsWith(")")) {
                val inner = spec.substring(7, spec.length - 1)
                result.add(inner)
                val slash = inner.indexOf('/')
                if (slash != -1) {
                    val pkg = inner.substring(0, slash)
                    val cls = inner.substring(slash + 1)
                    val fullCls = if (cls.startsWith(".")) pkg + cls else cls
                    result.add("$pkg/$fullCls")
                    result.add(fullCls)
                }
            } else {
                result.add(spec)
            }
        }
        return result
    }

    override fun isTileActive(pkg: String, cls: String, component: String): Boolean {
        val shortCls = if (cls.startsWith(pkg)) cls.substring(pkg.length) else cls
        return activeTilesSet.contains("$pkg/$shortCls") ||
            activeTilesSet.contains("$pkg/$cls") ||
            activeTilesSet.contains(cls) ||
            activeTilesSet.contains(component)
    }

    override fun onToggleTileQs(item: TextActionItem) {
        val willAdd = !item.isTileAdded
        if (updateTileAdded(item, willAdd)) {
            adapter.notifyDataSetChanged()
            val msg = if (willAdd) R.string.tile_added_success else R.string.tile_removed_success
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateTileAdded(item: TextActionItem, willAdd: Boolean): Boolean {
        val method = if (willAdd) TileSettings.ADD else TileSettings.REMOVE
        when (TileSettings.update(this, method, item.componentName)) {
            TileSettings.UpdateResult.SUCCESS -> {
                item.isTileAdded = willAdd
                if (willAdd) {
                    activeTilesSet.add(item.componentName)
                } else {
                    activeTilesSet.remove(item.componentName)
                }
                return true
            }
            TileSettings.UpdateResult.LAYOUT_UNAVAILABLE ->
                Toast.makeText(this, R.string.tile_layout_unavailable, Toast.LENGTH_SHORT).show()
            TileSettings.UpdateResult.MISSING_LAYOUT ->
                Toast.makeText(this, R.string.tile_layout_missing, Toast.LENGTH_LONG).show()
            TileSettings.UpdateResult.WRITE_FAILED ->
                Toast.makeText(this, R.string.tile_update_failed, Toast.LENGTH_SHORT).show()
        }
        return false
    }

    override fun onItemClick(item: TextActionItem) {
        val toggleActionTitle = if (item.isTileAdded) {
            getString(R.string.action_remove_tile)
        } else {
            getString(R.string.action_add_to_qs)
        }

        val desc = buildString {
            if (item.appName.isNotBlank()) append(item.appName).append("\n")
            append(item.componentName)
        }

        AlertDialog.Builder(this)
            .setTitle(item.label)
            .setMessage(desc)
            .setIcon(item.icon)
            .setPositiveButton(R.string.action_launch_app) { _, _ ->
                val launchIntent = packageManager.getLaunchIntentForPackage(item.packageName)
                if (launchIntent != null) {
                    startActivity(launchIntent)
                } else {
                    Toast.makeText(this, R.string.empty_no_apps_available_tile, Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton(toggleActionTitle) { _, _ ->
                onToggleTileQs(item)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun blacklistOf(config: RuleConfig): Set<String> = config.tileBlacklist
    override fun orderOf(config: RuleConfig): List<String> = emptyList()

    override fun withRules(config: RuleConfig, blacklist: Set<String>, order: List<String>): RuleConfig =
        config.copy(tileBlacklist = blacklist)

    override fun onPrepareStash(item: TextActionItem): Boolean =
        !item.isTileAdded || updateTileAdded(item, willAdd = false)

    override fun onUndoStash(item: TextActionItem): Boolean =
        updateTileAdded(item, willAdd = true)

    override fun onCreateExtra(container: android.view.ViewGroup) {
        btnBackup.visibility = android.view.View.VISIBLE
        btnBackup.setOnClickListener {
            startActivity(Intent(this, TileBackupActivity::class.java))
        }
    }
}
