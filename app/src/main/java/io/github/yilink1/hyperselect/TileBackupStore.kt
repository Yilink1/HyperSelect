package io.github.yilink1.hyperselect

import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TileBackupItem(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tiles: String
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("id", id)
        obj.put("name", name)
        obj.put("timestamp", timestamp)
        obj.put("tiles", tiles)
        return obj
    }

    companion object {
        fun fromJson(obj: JSONObject, fallbackName: String = ""): TileBackupItem {
            return TileBackupItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name").ifBlank { fallbackName },
                timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                tiles = obj.optString("tiles", "")
            )
        }
    }
}

object TileBackupStore {
    private const val PREF_KEY_BACKUPS = "tile_layout_backups"

    private val SYSTEM_TILE_NAME_RES = mapOf(
        "wifi" to R.string.tile_sys_wifi,
        "cell" to R.string.tile_sys_cell,
        "bt" to R.string.tile_sys_bt,
        "flashlight" to R.string.tile_sys_flashlight,
        "screenshot" to R.string.tile_sys_screenshot,
        "mute" to R.string.tile_sys_mute,
        "batterysaver" to R.string.tile_sys_batterysaver,
        "rotation" to R.string.tile_sys_rotation,
        "hotspot" to R.string.tile_sys_hotspot,
        "airplane" to R.string.tile_sys_airplane,
        "papermode" to R.string.tile_sys_papermode,
        "gps" to R.string.tile_sys_gps,
        "quietmode" to R.string.tile_sys_quietmode,
        "night" to R.string.tile_sys_night,
        "reduce_brightness" to R.string.tile_sys_reduce_brightness,
        "screenrecorder" to R.string.tile_sys_screenrecorder,
        "aisubtitles" to R.string.tile_sys_aisubtitles,
        "freeformhang" to R.string.tile_sys_freeformhang,
        "taplus_tile" to R.string.tile_sys_taplus_tile
    )

    private val SYSTEM_TILE_LITERAL_NAMES = mapOf(
        "nfc" to "NFC",
        "vowifi1" to "VoWiFi 1",
        "vowifi2" to "VoWiFi 2"
    )

    fun loadBackups(context: Context): MutableList<TileBackupItem> {
        val jsonStr = RuleStore.getPrefs(context).getString(PREF_KEY_BACKUPS, null) ?: return mutableListOf()
        val list = mutableListOf<TileBackupItem>()
        val fallbackName = context.getString(R.string.snapshot_unnamed)
        runCatching {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(TileBackupItem.fromJson(obj, fallbackName))
            }
        }
        return list
    }

    fun saveBackups(context: Context, list: List<TileBackupItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        RuleStore.getPrefs(context).edit().putString(PREF_KEY_BACKUPS, arr.toString()).apply()
    }

    fun addBackup(context: Context, item: TileBackupItem) {
        val list = loadBackups(context)
        list.add(0, item)
        saveBackups(context, list)
    }

    fun deleteBackup(context: Context, id: String) {
        val list = loadBackups(context)
        list.removeAll { it.id == id }
        saveBackups(context, list)
    }

    fun renameBackup(context: Context, id: String, newName: String) {
        val list = loadBackups(context)
        val target = list.firstOrNull { it.id == id } ?: return
        target.name = newName
        saveBackups(context, list)
    }

    fun parsePreviewLabels(context: Context, tilesStr: String): List<String> {
        val pm = context.packageManager
        val rawList = tilesStr.split(",").map { it.trim() }.filter { it.isNotEmpty() && it != "edit" }
        val labels = mutableListOf<String>()

        for (spec in rawList) {
            if (spec.startsWith("custom(") && spec.endsWith(")")) {
                val inner = spec.substring(7, spec.length - 1)
                val slash = inner.indexOf('/')
                if (slash != -1) {
                    val pkg = inner.substring(0, slash)
                    val cls = inner.substring(slash + 1)
                    val fullCls = if (cls.startsWith(".")) pkg + cls else cls
                    val label = runCatching {
                        val sInfo = pm.getServiceInfo(ComponentName(pkg, fullCls), 0)
                        sInfo.loadLabel(pm)?.toString()
                    }.getOrNull() ?: runCatching {
                        pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
                    }.getOrNull() ?: cls.substringAfterLast('.')
                    labels.add(label)
                } else {
                    labels.add(inner.substringAfterLast('.'))
                }
            } else {
                val friendly = SYSTEM_TILE_NAME_RES[spec]?.let(context::getString)
                    ?: SYSTEM_TILE_LITERAL_NAMES[spec]
                    ?: spec
                labels.add(friendly)
            }
        }
        return labels
    }

    const val BACKUP_TYPE_TILES = "hyperselect_tile_backups"
    const val CURRENT_VERSION = 1

    fun exportToJson(items: List<TileBackupItem>): String {
        val root = JSONObject()
        root.put("type", BACKUP_TYPE_TILES)
        root.put("version", CURRENT_VERSION)
        root.put("timestamp", System.currentTimeMillis())
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        root.put("items", arr)
        return root.toString(2)
    }

    fun importFromJson(jsonStr: String): List<TileBackupItem>? {
        return runCatching {
            val trimmed = jsonStr.trim()
            val list = mutableListOf<TileBackupItem>()
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val arr = root.optJSONArray("items")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        list.add(TileBackupItem.fromJson(arr.getJSONObject(i)))
                    }
                }
            } else if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    list.add(TileBackupItem.fromJson(arr.getJSONObject(i)))
                }
            }
            if (list.isEmpty()) null else list
        }.getOrNull()
    }

    fun mergeBackups(context: Context, imported: List<TileBackupItem>): Int {
        val current = loadBackups(context)
        val existingTiles = current.map { it.tiles.trim() }.toMutableSet()
        val existingNames = current.map { it.name.trim() }.toMutableSet()
        var addedCount = 0
        for (item in imported) {
            val trimmedTiles = item.tiles.trim()
            if (trimmedTiles.isEmpty() || trimmedTiles in existingTiles) {
                // 内容完全一致或为空,直接去重跳过
                continue
            }
            var newName = item.name.ifBlank { context.getString(R.string.snapshot_imported_default) }
            if (newName in existingNames) {
                newName = context.getString(R.string.snapshot_imported_suffix, newName)
            }
            existingNames.add(newName)
            existingTiles.add(trimmedTiles)
            current.add(0, item.copy(id = UUID.randomUUID().toString(), name = newName))
            addedCount++
        }
        if (addedCount > 0) {
            saveBackups(context, current)
        }
        return addedCount
    }
}