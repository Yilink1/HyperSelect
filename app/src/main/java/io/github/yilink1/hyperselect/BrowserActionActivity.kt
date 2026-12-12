package io.github.yilink1.hyperselect

import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import java.io.File

/**
 * 浏览器：打开网页链接（http/https）时出现的应用列表。
 *
 * 只作用于网页链接的选择器，不影响打开本地文件。京东、淘宝、优酷、网易云音乐这类应用会声明
 * http/https 的 BROWSABLE 过滤器，弹出来时和浏览器长得一样，在这里收纳即可。
 */
class BrowserActionActivity : ManageListActivity() {

    override val screenTitle: String by lazy { getString(R.string.title_browser) }
    override val emptyText: String by lazy { getString(R.string.empty_no_apps_available_browser) }
    override val enablePinnedSection = true

    @Suppress("DEPRECATION")
    override fun queryTargets(pm: PackageManager): List<ResolveInfo> {
        // 只探测网页链接：带 host、带 path、带查询串、带 BROWSABLE 的几种形态都要覆盖，
        // 有些应用的过滤器写得很窄，少一种形态就会漏掉候选。
        val probes = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com/path")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com/path?q=1#frag")),
            Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com/path")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
                .apply { addCategory(Intent.CATEGORY_BROWSABLE) },
            Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com/"))
                .apply { addCategory(Intent.CATEGORY_BROWSABLE) }
        )
        return probes.flatMap { intent ->
            runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
        }
    }

    override fun blacklistOf(config: RuleConfig): Set<String> = config.browserBlacklist
    override fun orderOf(config: RuleConfig): List<String> = config.browserCustomOrder
    override fun withRules(config: RuleConfig, blacklist: Set<String>, order: List<String>): RuleConfig =
        config.copy(browserBlacklist = blacklist, browserCustomOrder = order)

    override fun testActions(): List<Pair<String, () -> Unit>> =
        listOf(Pair(getString(R.string.action_test_effect), { showTestDialog() }))

    private fun showTestDialog() {
        val options = arrayOf(
            getString(R.string.test_open_action_link),
            getString(R.string.test_open_action_web)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.test_open_dialog_title)
            .setItems(options) { _, which ->
                runCatching {
                    val chooserTitle: String
                    val target = when (which) {
                        0 -> {
                            chooserTitle = getString(R.string.test_open_action_link)
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com"))
                        }
                        else -> {
                            chooserTitle = getString(R.string.test_open_action_web)
                            val testFile = File(cacheDir, "hyper_test.html").apply {
                                val title = getString(R.string.test_open_html_title)
                                val body = getString(R.string.test_open_html_body)
                                writeText("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>HyperSelect</title></head><body><h3>$title</h3><p>$body</p></body></html>")
                            }
                            val fileUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", testFile)
                            Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(fileUri, "text/html")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                    }
                    startActivity(Intent.createChooser(target, chooserTitle))
                }.onFailure { e ->
                    Toast.makeText(this, getString(R.string.test_open_failed, e.message ?: ""), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }
}
