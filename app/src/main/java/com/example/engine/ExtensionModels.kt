package com.example.engine

import com.example.data.local.ExtensionEntity
import org.json.JSONArray
import org.json.JSONObject

data class ParsedContentScript(
    val matches: List<String>,
    val excludeMatches: List<String>,
    val jsFiles: List<String>,
    val cssFiles: List<String>,
    val runAt: String, // "document_start", "document_end", "document_idle"
    val allFrames: Boolean
)

data class ExtensionFileEntry(
    val relativePath: String,
    val sizeBytes: Long
)

data class ExtensionContextMenuItem(
    val extensionId: String,
    val extensionName: String,
    val menuId: String,
    val title: String,
    val contexts: List<String> = listOf("page")
)

data class MediaVariantOption(
    val label: String,
    val url: String,
    val kind: String, // VIDEO_MP4, HLS_STREAM, DASH_STREAM, AUDIO_M4A, SUBTITLE
    val bandwidthBps: Long = 0L
)

sealed interface ExtensionImportResult {
    data class Success(
        val extension: ExtensionEntity,
        val requiresPermissionApproval: Boolean = false
    ) : ExtensionImportResult

    data class Error(val message: String) : ExtensionImportResult
}

object ExtensionManifestParser {

    private val sensitivePermissionKeywords = setOf(
        "<all_urls>", "*://*/*", "cookies", "webRequest", "webRequestBlocking",
        "declarativeNetRequest", "tabs", "history", "bookmarks", "management",
        "nativeMessaging", "clipboardRead", "downloads"
    )

    fun parseContentScripts(contentScriptsJson: String): List<ParsedContentScript> {
        val result = mutableListOf<ParsedContentScript>()
        val arr = runCatching { JSONArray(contentScriptsJson) }.getOrNull() ?: return result
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            result.add(
                ParsedContentScript(
                    matches = obj.optJSONArray("matches").toStringList(),
                    excludeMatches = obj.optJSONArray("exclude_matches").toStringList(),
                    jsFiles = obj.optJSONArray("js").toStringList(),
                    cssFiles = obj.optJSONArray("css").toStringList(),
                    runAt = obj.optString("run_at", "document_idle"),
                    allFrames = obj.optBoolean("all_frames", false)
                )
            )
        }
        return result
    }

    fun parsePermissions(permissionsJson: String): List<String> {
        return runCatching { JSONArray(permissionsJson) }.getOrNull().toStringList()
    }

    fun findSensitivePermissions(permissions: List<String>): List<String> {
        return permissions.filter { perm ->
            perm in sensitivePermissionKeywords || perm.startsWith("http") || perm.startsWith("*://")
        }
    }

    fun parseDnrRulePaths(manifestText: String): List<String> {
        return runCatching {
            val json = JSONObject(manifestText)
            val dnr = json.optJSONObject("declarative_net_request") ?: return emptyList()
            val arr = dnr.optJSONArray("rule_resources") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val enabled = item.optBoolean("enabled", true)
                    val path = item.optString("path")
                    if (enabled && path.isNotBlank()) add(path)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val value = optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }

    /**
     * Converts Chrome/Firefox WebExtension match patterns (e.g., all_urls, wildcard hosts)
     * into a compiled Regex matcher.
     */
    fun matchesWebExtPattern(url: String, pattern: String): Boolean {
        val p = pattern.trim()
        if (p == "<all_urls>" || p == "*://*/*" || p == "*://*:*/*") {
            return url.startsWith("http://") || url.startsWith("https://")
        }
        val schemeEnd = p.indexOf("://")
        if (schemeEnd <= 0) return false
        val schemePart = p.substring(0, schemeEnd)
        val rest = p.substring(schemeEnd + 3)
        val pathStart = rest.indexOf('/')
        val hostPart = if (pathStart >= 0) rest.substring(0, pathStart) else rest
        val pathPart = if (pathStart >= 0) rest.substring(pathStart) else "/*"

        val schemeRegex = when (schemePart) {
            "*" -> "https?"
            else -> Regex.escape(schemePart)
        }
        val hostRegex = when {
            hostPart == "*" -> "[^/]+"
            hostPart.startsWith("*.") -> "(?:[^/]+\\.)?" + Regex.escape(hostPart.removePrefix("*."))
            else -> Regex.escape(hostPart)
        }
        val pathRegex = buildString {
            for (ch in pathPart) {
                if (ch == '*') append(".*") else append(Regex.escape(ch.toString()))
            }
        }
        val regex = runCatching {
            Regex("^$schemeRegex://$hostRegex$pathRegex$", RegexOption.IGNORE_CASE)
        }.getOrNull() ?: return false
        return regex.matches(url)
    }

    fun normalizeManifest(
        manifestText: String,
        fallbackId: String,
        sourceType: String,
        installDirName: String,
        defaultEnabled: Boolean = true
    ): ExtensionEntity {
        val json = JSONObject(manifestText)
        val manifestVersion = json.optInt("manifest_version", 3)
        val name = json.optString("name").ifBlank { "Extension sans nom" }.take(80)
        val version = json.optString("version", "1.0.0").take(32)
        val description = json.optString("description", "").take(300)

        // Permissions (MV2 permissions + MV3 host_permissions)
        val perms = mutableSetOf<String>()
        json.optJSONArray("permissions")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { perms.add(it) }
            }
        }
        json.optJSONArray("host_permissions")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { perms.add(it) }
            }
        }

        // Action / Browser Action popup (Chrome MV3 `action`, Chrome/Firefox MV2 `browser_action`, `page_action`)
        val actionObj = json.optJSONObject("action")
            ?: json.optJSONObject("browser_action")
            ?: json.optJSONObject("page_action")
        val popupPath = actionObj?.optString("default_popup")?.takeIf { it.isNotBlank() }

        // Desktop-style Side Panel / Sidebar Action (Chrome MV3 `side_panel`, Firefox `sidebar_action`)
        val sidePanelPath = json.optJSONObject("side_panel")
            ?.optString("default_path")
            ?.takeIf { it.isNotBlank() }
            ?: json.optJSONObject("sidebar_action")
                ?.optString("default_panel")
                ?.takeIf { it.isNotBlank() }

        // Background script (MV3 `service_worker` or MV2/Firefox `scripts`)
        val bgObj = json.optJSONObject("background")
        val backgroundPath = bgObj?.optString("service_worker")?.takeIf { it.isNotBlank() }
            ?: bgObj?.optJSONArray("scripts")?.optString(0)?.takeIf { it.isNotBlank() }

        val contentScriptsArray = json.optJSONArray("content_scripts") ?: JSONArray()

        // Firefox gecko ID if present, otherwise deterministic/generated ID
        val geckoId = json.optJSONObject("browser_specific_settings")
            ?.optJSONObject("gecko")
            ?.optString("id")
            ?.takeIf { it.isNotBlank() }
        val sanitizedId = (geckoId ?: fallbackId)
            .replace(Regex("[^a-zA-Z0-9_.-]"), "_")
            .take(64)

        return ExtensionEntity(
            id = sanitizedId,
            name = name,
            version = version,
            description = description,
            manifestVersion = manifestVersion,
            enabled = defaultEnabled,
            sourceType = sourceType,
            installDirName = installDirName,
            permissionsJson = JSONArray(perms.toList()).toString(),
            contentScriptsJson = contentScriptsArray.toString(),
            popupPath = popupPath,
            sidePanelPath = sidePanelPath,
            backgroundPath = backgroundPath,
            installedAt = System.currentTimeMillis()
        )
    }
}
