package com.example.engine

import android.net.Uri
import com.example.data.local.BookmarkEntity
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import kotlin.math.pow
import kotlin.math.roundToLong

enum class UserAgentPreset(
    val id: String,
    val labelFr: String,
    val userAgentString: String?
) {
    MOBILE_DEFAULT("mobile", "Android (Défaut)", null),
    DESKTOP_CHROME(
        "desktop_chrome",
        "Chrome Bureau (Win)",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    ),
    DESKTOP_FIREFOX(
        "desktop_firefox",
        "Firefox Bureau (Linux)",
        "Mozilla/5.0 (X11; Linux x86_64; rv:136.0) Gecko/20100101 Firefox/136.0"
    ),
    MAC_SAFARI(
        "mac_safari",
        "Safari macOS",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
    );

    companion object {
        fun fromId(id: String?): UserAgentPreset =
            entries.firstOrNull { it.id == id } ?: MOBILE_DEFAULT
    }
}

data class SpeedDialShortcut(
    val id: String,
    val title: String,
    val url: String
)

object SpeedDialCodec {
    val defaultShortcuts: List<SpeedDialShortcut> = listOf(
        SpeedDialShortcut("sd_google", "Google", "https://www.google.com"),
        SpeedDialShortcut("sd_wiki", "Wikipédia", "https://fr.wikipedia.org"),
        SpeedDialShortcut("sd_github", "GitHub", "https://github.com"),
        SpeedDialShortcut("sd_mdn", "MDN Web Docs", "https://developer.mozilla.org/fr/"),
        SpeedDialShortcut("sd_youtube", "YouTube", "https://m.youtube.com"),
        SpeedDialShortcut("sd_gmail", "Gmail", "https://mail.google.com")
    )

    fun decode(json: String?): List<SpeedDialShortcut> {
        if (json.isNullOrBlank()) return defaultShortcuts
        return runCatching {
            val arr = JSONArray(json)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val url = obj.optString("url")
                    if (id.isNotBlank() && url.isNotBlank()) {
                        add(SpeedDialShortcut(id, title.ifBlank { url }, url))
                    }
                }
            }
            list.ifEmpty { defaultShortcuts }
        }.getOrDefault(defaultShortcuts)
    }

    fun encode(items: List<SpeedDialShortcut>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                }
            )
        }
        return arr.toString()
    }
}

object TrackingUrlCleaner {
    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "fbclid", "gclid", "dclid", "yclid", "msclkid", "mc_eid",
        "mc_cid", "igshid", "igsh", "ref_src", "ref_url", "si", "_hsenc", "_hsmi",
        "spm", "vero_id", "wickedid", "oly_anon_id", "oly_enc_id"
    )

    fun cleanUrl(rawUrl: String): Pair<String, Int> {
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
            return rawUrl to 0
        }
        return runCatching {
            val uri = Uri.parse(rawUrl)
            val names = uri.queryParameterNames
            if (names.isEmpty()) return rawUrl to 0

            var removed = 0
            val builder = uri.buildUpon().clearQuery()
            for (name in names) {
                val lower = name.lowercase()
                if (lower in trackingParams || lower.startsWith("utm_")) {
                    removed++
                } else {
                    uri.getQueryParameters(name).forEach { value ->
                        builder.appendQueryParameter(name, value)
                    }
                }
            }
            if (removed == 0) rawUrl to 0 else builder.build().toString() to removed
        }.getOrDefault(rawUrl to 0)
    }
}

object OmniboxCalculator {
    fun tryEvaluate(rawInput: String): String? {
        val cleaned = rawInput.trim().removePrefix("=").trim()
        if (cleaned.length < 3 || cleaned.length > 64) return null
        if (!cleaned.any { it in "+-*/^%" }) return null
        if (cleaned.any { !it.isDigit() && it !in "+-*/^%(). " }) return null
        if (cleaned.count { it.isDigit() } < 2) return null

        return runCatching {
            val parser = ExprParser(cleaned.replace(" ", ""))
            val value = parser.parseExpression()
            if (!parser.isAtEnd() || value.isNaN() || value.isInfinite()) return null
            val rounded = value.roundToLong()
            if (kotlin.math.abs(value - rounded.toDouble()) < 1e-9) {
                rounded.toString()
            } else {
                String.format(java.util.Locale.US, "%.6f", value).trimEnd('0').trimEnd('.')
            }
        }.getOrNull()
    }

    private class ExprParser(private val s: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= s.length

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parsePower() }
                    '/' -> { pos++; val d = parsePower(); if (d == 0.0) throw ArithmeticException(); x /= d }
                    '%' -> { pos++; val d = parsePower(); if (d == 0.0) throw ArithmeticException(); x %= d }
                    else -> break
                }
            }
            return x
        }

        private fun parsePower(): Double {
            val x = parseFactor()
            return if (pos < s.length && s[pos] == '^') {
                pos++
                x.pow(parsePower())
            } else x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') { pos++; return parseFactor() }
            if (pos < s.length && s[pos] == '-') { pos++; return -parseFactor() }
            if (pos < s.length && s[pos] == '(') {
                pos++
                val x = parseExpression()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException()
                pos++
                return x
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException()
            return s.substring(start, pos).toDouble()
        }
    }
}

object StrongPasswordGenerator {
    private val random = SecureRandom()
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%&*_-+=?"

    fun generate(
        length: Int = 16,
        includeUpper: Boolean = true,
        includeDigits: Boolean = true,
        includeSymbols: Boolean = true
    ): String {
        val safeLen = length.coerceIn(8, 32)
        val pool = StringBuilder(LOWER)
        val required = mutableListOf<Char>()
        required.add(LOWER[random.nextInt(LOWER.length)])

        if (includeUpper) {
            pool.append(UPPER)
            required.add(UPPER[random.nextInt(UPPER.length)])
        }
        if (includeDigits) {
            pool.append(DIGITS)
            required.add(DIGITS[random.nextInt(DIGITS.length)])
        }
        if (includeSymbols) {
            pool.append(SYMBOLS)
            required.add(SYMBOLS[random.nextInt(SYMBOLS.length)])
        }

        val chars = CharArray(safeLen) { i ->
            if (i < required.size) required[i] else pool[random.nextInt(pool.length)]
        }
        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun evaluateStrength(password: String): Pair<String, Float> {
        if (password.isEmpty()) return "Vide" to 0f
        var score = 0
        if (password.length >= 8) score += 25
        if (password.length >= 12) score += 20
        if (password.length >= 16) score += 15
        if (password.any { it.isUpperCase() }) score += 10
        if (password.any { it.isLowerCase() }) score += 10
        if (password.any { it.isDigit() }) score += 10
        if (password.any { !it.isLetterOrDigit() }) score += 10
        val label = when {
            score >= 85 -> "Très fort"
            score >= 65 -> "Fort"
            score >= 45 -> "Moyen"
            else -> "Faible"
        }
        return label to (score.coerceIn(0, 100) / 100f)
    }
}

object NetscapeBookmarkCodec {
    fun exportHtml(bookmarks: List<BookmarkEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>Favoris Kestrel</TITLE>")
        sb.appendLine("<H1>Favoris Kestrel</H1>")
        sb.appendLine("<DL><p>")
        bookmarks.groupBy { it.folder.ifBlank { "Général" } }.forEach { (folder, items) ->
            sb.appendLine("    <DT><H3>${escapeHtml(folder)}</H3>")
            sb.appendLine("    <DL><p>")
            items.forEach { bm ->
                val addDate = bm.createdAt / 1000L
                sb.appendLine("        <DT><A HREF=\"${escapeHtml(bm.url)}\" ADD_DATE=\"$addDate\">${escapeHtml(bm.title)}</A>")
            }
            sb.appendLine("    </DL><p>")
        }
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    fun importHtml(html: String): List<Triple<String, String, String>> {
        val regex = Regex("""<a\s+[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        return regex.findAll(html).mapNotNull { match ->
            val url = match.groupValues[1].trim()
            val title = match.groupValues[2].replace(Regex("<[^>]+>"), "").trim().ifBlank { url }
            if (url.startsWith("http://") || url.startsWith("https://")) {
                Triple(title, url, "Importés")
            } else null
        }.toList()
    }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}

data class ReaderArticleResult(
    val title: String = "",
    val url: String = "",
    val byline: String = "",
    val paragraphs: List<String> = emptyList(),
    val wordCount: Int = 0,
    val readingMinutes: Int = 1
)

data class FindInPageState(
    val visible: Boolean = false,
    val query: String = "",
    val activeMatchIndex: Int = 0,
    val totalMatches: Int = 0
)

data class PomodoroState(
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false,
    val isBreakMode: Boolean = false,
    val completedSessions: Int = 0
)

data class SslCertInspectionResult(
    val url: String = "",
    val isHttps: Boolean = false,
    val issuedToCn: String = "",
    val issuedToOrg: String = "",
    val issuedByCn: String = "",
    val issuedByOrg: String = "",
    val validFrom: String = "",
    val validUntil: String = "",
    val trackerParamsStrippedInfo: String = ""
)

data class LinkExtractItem(
    val text: String,
    val href: String
)

data class MediaExtractItem(
    val kind: String,
    val src: String,
    val alt: String
)

data class SeoAuditResult(
    val title: String = "",
    val titleLength: Int = 0,
    val metaDescription: String = "",
    val metaDescLength: Int = 0,
    val canonicalUrl: String = "",
    val viewportMeta: String = "",
    val ogTitle: String = "",
    val h1Count: Int = 0,
    val h2Count: Int = 0,
    val wordCount: Int = 0,
    val readingMinutes: Int = 0,
    val imagesMissingAltCount: Int = 0,
    val emptyLinksCount: Int = 0,
    val langAttribute: String = "",
    val scorePercent: Int = 0
)

data class PageLinksMediaResult(
    val links: List<LinkExtractItem> = emptyList(),
    val media: List<MediaExtractItem> = emptyList()
)

data class KestrelCapabilityItem(
    val number: Int,
    val category: String,
    val title: String,
    val description: String,
    val actionId: String
)

val KESTREL_50_FEATURES_CATALOG: List<KestrelCapabilityItem> = listOf(
    KestrelCapabilityItem(1, "Navigation", "Mode Bureau (Desktop)", "Bascule l'affichage en version PC complète.", "toggle_desktop"),
    KestrelCapabilityItem(2, "Navigation", "Sélecteur User-Agent", "Choisit Chrome Win, Firefox Linux, Safari macOS ou Android.", "ua_preset"),
    KestrelCapabilityItem(3, "Navigation", "Zoom Web (50% - 200%)", "Agrandit ou réduit le texte de la page active.", "zoom_controls"),
    KestrelCapabilityItem(4, "Lecture", "Mode Lecture épuré", "Extrait l'article sans publicité ni menus.", "open_reader"),
    KestrelCapabilityItem(5, "Lecture", "Thèmes Sépia / Sombre / Papier", "Adapte le confort visuel dans le Mode Lecture.", "open_reader"),
    KestrelCapabilityItem(6, "Lecture", "Lecture audio (Synthèse vocale)", "Lit l'article à voix haute via Android TTS.", "open_reader_tts"),
    KestrelCapabilityItem(7, "Page", "Rechercher dans la page", "Localise chaque occurrence avec compteur X/Y.", "find_in_page"),
    KestrelCapabilityItem(8, "Page", "Mode Plein écran immersif", "Masque les barres pour profiter de tout l'écran.", "toggle_fullscreen"),
    KestrelCapabilityItem(9, "Apparence", "Mode Sombre forcé Web", "Applique un thème sombre sur tous les sites web.", "toggle_force_dark"),
    KestrelCapabilityItem(10, "Réseau", "Économiseur de données (Sans images)", "Bloque le chargement des images pour économiser la data.", "toggle_data_saver"),
    KestrelCapabilityItem(11, "Confidentialité", "Nettoyeur anti-tracking URL", "Supprime automatiquement utm_*, fbclid, gclid.", "toggle_strip_trackers"),
    KestrelCapabilityItem(12, "Partage", "Copier le lien propre", "Copie l'URL nettoyée de tout paramètre de suivi.", "copy_clean_url"),
    KestrelCapabilityItem(13, "Partage", "Partager la page (Android)", "Envoie le lien vers n'importe quelle application.", "share_page"),
    KestrelCapabilityItem(14, "Page", "Traduire en Français", "Ouvre la traduction complète de la page active.", "translate_page"),
    KestrelCapabilityItem(15, "Export", "Exporter la page en PDF", "Génère un PDF via le service d'impression Android.", "export_pdf"),
    KestrelCapabilityItem(16, "Fichiers", "Gestionnaire de téléchargements", "Télécharge via Android DownloadManager et suit l'historique.", "open_downloads"),
    KestrelCapabilityItem(17, "Hors ligne", "Capture HTML hors ligne", "Sauvegarde la page entière pour lecture sans réseau.", "save_offline"),
    KestrelCapabilityItem(18, "Média", "Couper le son de l'onglet", "Rend muettes toutes les vidéos et pistes audio de la page.", "toggle_mute"),
    KestrelCapabilityItem(19, "Média", "Vidéo HTML5 plein écran", "Prend en charge le mode cinéma natif des lecteurs vidéo.", "info_video_fs"),
    KestrelCapabilityItem(20, "Page", "Retour rapide en haut / bas", "Saute instantanément en haut ou en pied de page.", "scroll_top"),
    KestrelCapabilityItem(21, "Lecture", "Compteur de mots & temps", "Calcule le nombre de mots et la durée de lecture.", "open_reader"),
    KestrelCapabilityItem(22, "Sécurité", "Inspecteur de certificat SSL/TLS", "Affiche l'émetteur, l'organisation et la validité HTTPS.", "inspect_ssl"),
    KestrelCapabilityItem(23, "Confidentialité", "Bouclier anti-empreinte Canvas", "Bruite les empreintes Canvas/WebGL contre le pistage.", "toggle_anti_fp"),
    KestrelCapabilityItem(24, "Onglets", "Épingler / Désépingler l'onglet", "Garde vos onglets essentiels verrouillés en tête de liste.", "pin_tab"),
    KestrelCapabilityItem(25, "Onglets", "Dupliquer l'onglet actif", "Ouvre une copie immédiate de la page en cours.", "duplicate_tab"),
    KestrelCapabilityItem(26, "Onglets", "Rouvrir le dernier onglet fermé", "Restaure instantanément l'onglet fermé par erreur.", "reopen_closed_tab"),
    KestrelCapabilityItem(27, "Onglets", "Fermer les autres onglets", "Nettoie la session tout en gardant les onglets épinglés.", "close_other_tabs"),
    KestrelCapabilityItem(28, "Onglets", "Fermer tous les onglets privés", "Efface d'un geste toutes les sessions privées ouvertes.", "close_private_tabs"),
    KestrelCapabilityItem(29, "Onglets", "Recherche dans les onglets", "Filtre instantanément vos onglets par titre ou domaine.", "open_tabs"),
    KestrelCapabilityItem(30, "Confidentialité", "Effacer cookies du site actif", "Réinitialise uniquement les cookies du domaine courant.", "clear_site_cookies"),
    KestrelCapabilityItem(31, "Omnibox", "Calculatrice instantanée", "Tapez 25*4 ou (10+5)/3 dans l'Omnibox pour le résultat.", "demo_calc"),
    KestrelCapabilityItem(32, "Accueil", "Raccourcis Speed Dial personnalisés", "Ajoutez ou supprimez vos tuiles d'accès rapide.", "open_start"),
    KestrelCapabilityItem(33, "Utilitaires", "Bloc-notes rapide persistant", "Prenez des notes pendant votre navigation, sauvées en local.", "open_utilities"),
    KestrelCapabilityItem(34, "Utilitaires", "Minuteur Focus Pomodoro", "Sessions de concentration 25 min et pauses 5 min intégrées.", "open_utilities"),
    KestrelCapabilityItem(35, "Sécurité", "Générateur de mots de passe forts", "Crée des clés aléatoires SecureRandom jusqu'à 32 caractères.", "open_utilities"),
    KestrelCapabilityItem(36, "Sécurité", "Score d'entropie mot de passe", "Évalue en direct la solidité des mots de passe saisis.", "open_passwords"),
    KestrelCapabilityItem(37, "Favoris", "Importer favoris Chrome/Firefox", "Importe un fichier standard bookmarks.html.", "open_bookmarks"),
    KestrelCapabilityItem(38, "Favoris", "Exporter favoris en HTML", "Exporte votre collection au format universel bookmarks.html.", "open_bookmarks"),
    KestrelCapabilityItem(39, "Dev & Audit", "Extracteur de tous les liens", "Liste et ouvre chaque lien hypertexte détecté sur la page.", "open_devtools_seo"),
    KestrelCapabilityItem(40, "Dev & Audit", "Extracteur d'images & médias", "Recense toutes les images, vidéos et pistes audio.", "open_devtools_seo"),
    KestrelCapabilityItem(41, "Dev & Audit", "Audit SEO & balises Meta", "Analyse titre, description, H1, canonical et score SEO.", "open_devtools_seo"),
    KestrelCapabilityItem(42, "Dev & Audit", "Audit Accessibilité & surlignage", "Repère et surligne les images sans texte alternatif alt.", "highlight_a11y"),
    KestrelCapabilityItem(43, "Dev & Audit", "Injecteur CSS en direct", "Applique des règles CSS personnalisées sur la page active.", "open_devtools_seo"),
    KestrelCapabilityItem(44, "Dev & Audit", "Éditeur live (DesignMode)", "Permet d'éditer directement le texte de n'importe quel site.", "toggle_design_mode"),
    KestrelCapabilityItem(45, "Dev & Audit", "Suppression ciblée Stockage/Cookie", "Supprime une clé précise de localStorage ou cookie.", "open_devtools"),
    KestrelCapabilityItem(46, "Dev & Audit", "Export JSON complet DevTools", "Copie le rapport technique DOM + CSS + SEO en JSON.", "export_devtools_json"),
    KestrelCapabilityItem(47, "Confidentialité", "Tableau de bord Confidentialité", "Affiche pubs bloquées, traqueurs retirés et RAM.", "open_utilities"),
    KestrelCapabilityItem(48, "Recherche", "Bascule rapide moteur recherche", "Change de Google à DuckDuckGo, Qwant ou Wikipédia.", "open_toolbox_settings"),
    KestrelCapabilityItem(49, "Navigation", "Saut direct bas de page", "Fait défiler jusqu'au pied de page en un geste.", "scroll_bottom"),
    KestrelCapabilityItem(50, "Boîte à outils", "Catalogue interactif 50 outils", "Recherche et lance chaque outil Kestrel depuis un seul menu.", "open_catalog")
)
