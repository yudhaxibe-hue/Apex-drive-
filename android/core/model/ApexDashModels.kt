package com.apexdrive.core.model

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class DashWidgetStyle(
    val bgColor: String = "#151922",
    val accentColor: String = "#00E5FF",
    val needleColor: String = "#FF334B",
    val borderColor: String = "#2B3342",
    val opacity: Float = 1.0f,
    val texture: String = "none"
)

data class DashWidgetInstance(
    val id: String,
    val type: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val z: Int = 1,
    val style: DashWidgetStyle = DashWidgetStyle(),
    val config: Map<String, String> = emptyMap()
)

data class ApexDashPage(
    val id: String,
    val name: String,
    val backgroundTexture: String = "carbon",
    val widgets: List<DashWidgetInstance>
)

data class ApexDashProfile(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val gridSize: Int = 16,
    val pages: List<ApexDashPage>
)

data class ApexDashValidationResult(
    val ok: Boolean,
    val profile: ApexDashProfile? = null,
    val errors: List<String> = emptyList()
)

object ApexDashValidator {
    val ALLOWED_WIDGET_TYPES = setOf(
        "analog-dial",
        "digital-tile",
        "rpm-led-bar",
        "gear-drivetrain",
        "telltale-bar",
        "trip-job-nav",
        "button-switch"
    )

    private val SAFE_COLOR_RE = Regex("^#[0-9a-fA-F]{6,8}$")
    private val FORBIDDEN_KEYS = setOf("__proto__", "constructor", "prototype", "rawKey", "scanCode", "keyCode", "script", "html")

    fun sanitizeText(text: String, maxLen: Int = 64): String =
        text.replace(Regex("[<>&\"'`\\\\]"), "").trim().take(maxLen)

    fun validateJson(rawJson: String): ApexDashValidationResult {
        if (rawJson.length > 1_500_000) {
            return ApexDashValidationResult(false, errors = listOf("Payload exceeds 1.5 MB limit"))
        }
        val root = try { JSONObject(rawJson) } catch (e: Exception) {
            return ApexDashValidationResult(false, errors = listOf("Invalid JSON: ${e.message}"))
        }
        val errors = mutableListOf<String>()

        if (root.optInt("schemaVersion", -1) != 1) {
            errors += "Unsupported schemaVersion"
        }
        val id = sanitizeText(root.optString("id", ""), 64).replace(Regex("[^A-Za-z0-9_\\-:.]"), "")
        val name = sanitizeText(root.optString("name", ""), 80)
        if (id.isEmpty()) errors += "Missing profile id"
        if (name.isEmpty()) errors += "Missing profile name"

        val assetsObj = root.optJSONObject("assets")
        if (assetsObj != null) {
            if (assetsObj.length() > 12) errors += "Too many embedded assets"
            val keys = assetsObj.keys()
            while (keys.hasNext()) {
                val ak = keys.next()
                val uri = assetsObj.optString(ak, "")
                if (uri.length > 200_000 || !Regex("^data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$").matches(uri)) {
                    errors += "Disallowed image asset '$ak'"
                }
            }
        }

        val pagesArr = root.optJSONArray("pages")
        if (pagesArr == null || pagesArr.length() == 0) {
            errors += "pages must be non-empty"
            return ApexDashValidationResult(false, errors = errors)
        }
        if (pagesArr.length() > 8) errors += "Too many pages (max 8)"

        val pages = mutableListOf<ApexDashPage>()
        var totalWidgets = 0

        for (pIdx in 0 until minOf(pagesArr.length(), 8)) {
            val pObj = pagesArr.optJSONObject(pIdx) ?: continue
            val pageId = sanitizeText(pObj.optString("id", "page-${pIdx + 1}"), 64).ifEmpty { "page-${pIdx + 1}" }
            val pageName = sanitizeText(pObj.optString("name", "Page ${pIdx + 1}"), 48).ifEmpty { "Page ${pIdx + 1}" }
            val bgTex = pObj.optString("backgroundTexture", "carbon")
                .takeIf { it in setOf("none", "carbon", "brushed-metal", "slate", "custom-image") } ?: "carbon"

            val wArr = pObj.optJSONArray("widgets") ?: JSONArray()
            if (wArr.length() > 64) {
                errors += "Page '$pageId' exceeds 64 widgets"
                continue
            }

            val widgets = mutableListOf<DashWidgetInstance>()
            for (wIdx in 0 until wArr.length()) {
                totalWidgets++
                if (totalWidgets > 192) {
                    errors += "Total widget count exceeds 192"
                    break
                }
                val wObj = wArr.optJSONObject(wIdx) ?: continue
                val wId = sanitizeText(wObj.optString("id", "$pageId-w$wIdx"), 64).ifEmpty { "$pageId-w$wIdx" }
                val wType = wObj.optString("type", "").trim()
                if (wType !in ALLOWED_WIDGET_TYPES) {
                    errors += "Disallowed widget type '$wType'"
                    continue
                }

                val stObj = wObj.optJSONObject("style")
                val style = DashWidgetStyle(
                    bgColor = stObj?.optString("bgColor")?.takeIf { SAFE_COLOR_RE.matches(it) } ?: "#151922",
                    accentColor = stObj?.optString("accentColor")?.takeIf { SAFE_COLOR_RE.matches(it) } ?: "#00E5FF",
                    needleColor = stObj?.optString("needleColor")?.takeIf { SAFE_COLOR_RE.matches(it) } ?: "#FF334B",
                    borderColor = stObj?.optString("borderColor")?.takeIf { SAFE_COLOR_RE.matches(it) } ?: "#2B3342",
                    opacity = (stObj?.optDouble("opacity", 1.0)?.toFloat() ?: 1.0f).coerceIn(0.1f, 1.0f),
                    texture = stObj?.optString("texture", "none")?.takeIf { it in setOf("none", "carbon", "brushed-metal") } ?: "none"
                )

                val cfgObj = wObj.optJSONObject("config")
                val cfgMap = mutableMapOf<String, String>()
                if (cfgObj != null) {
                    val ck = cfgObj.keys()
                    while (ck.hasNext()) {
                        val k = ck.next()
                        if (k in FORBIDDEN_KEYS) {
                            if (k == "__proto__" || k == "constructor" || k == "prototype") errors += "Forbidden key '$k'"
                            continue
                        }
                        val v = sanitizeText(cfgObj.opt(k)?.toString() ?: "", 96)
                        if (k == "actionId" && v !in Ets2KeymapCatalog.allowedIds) {
                            errors += "Unauthorized actionId '$v'"
                            continue
                        }
                        cfgMap[k] = v
                    }
                }
                if (wType == "button-switch" && cfgMap["actionId"].isNullOrEmpty()) {
                    errors += "button-switch '$wId' missing valid actionId"
                }

                widgets += DashWidgetInstance(
                    id = wId,
                    type = wType,
                    x = wObj.optDouble("x", 0.0).toFloat().coerceIn(0f, 4000f),
                    y = wObj.optDouble("y", 0.0).toFloat().coerceIn(0f, 4000f),
                    w = wObj.optDouble("w", 140.0).toFloat().coerceIn(48f, 2000f),
                    h = wObj.optDouble("h", 96.0).toFloat().coerceIn(48f, 2000f),
                    z = wObj.optInt("z", wIdx + 1).coerceIn(0, 1000),
                    style = style,
                    config = cfgMap
                )
            }

            pages += ApexDashPage(pageId, pageName, bgTex, widgets)
        }

        return if (errors.isEmpty()) {
            ApexDashValidationResult(
                ok = true,
                profile = ApexDashProfile(
                    schemaVersion = 1,
                    id = id,
                    name = name,
                    gridSize = root.optInt("gridSize", 16).coerceIn(4, 64),
                    pages = pages
                )
            )
        } else {
            ApexDashValidationResult(false, errors = errors)
        }
    }

    fun toJson(profile: ApexDashProfile): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("id", profile.id)
        root.put("name", profile.name)
        root.put("gridSize", profile.gridSize)

        val pArr = JSONArray()
        for (p in profile.pages) {
            val pObj = JSONObject()
            pObj.put("id", p.id)
            pObj.put("name", p.name)
            pObj.put("backgroundTexture", p.backgroundTexture)
            val wArr = JSONArray()
            for (w in p.widgets) {
                val wObj = JSONObject()
                wObj.put("id", w.id)
                wObj.put("type", w.type)
                wObj.put("x", w.x)
                wObj.put("y", w.y)
                wObj.put("w", w.w)
                wObj.put("h", w.h)
                wObj.put("z", w.z)
                val stObj = JSONObject()
                stObj.put("bgColor", w.style.bgColor)
                stObj.put("accentColor", w.style.accentColor)
                stObj.put("needleColor", w.style.needleColor)
                stObj.put("borderColor", w.style.borderColor)
                stObj.put("opacity", w.style.opacity)
                stObj.put("texture", w.style.texture)
                wObj.put("style", stObj)
                val cfgObj = JSONObject()
                for ((k, v) in w.config) cfgObj.put(k, v)
                wObj.put("config", cfgObj)
                wArr.put(wObj)
            }
            pObj.put("widgets", wArr)
            pArr.put(pObj)
        }
        root.put("pages", pArr)
        return root.toString(2)
    }
}

object ApexDashTemplates {
    val modernDigital = ApexDashProfile(
        id = "modern-digital-cockpit",
        name = "Modern Digital Truck Cockpit",
        pages = listOf(
            ApexDashPage(
                id = "digital-cluster",
                name = "Digital Cluster",
                widgets = listOf(
                    DashWidgetInstance("md-rpmbar", "rpm-led-bar", 16f, 12f, 700f, 44f, 1, config = mapOf("ledCount" to "18", "direction" to "center-out")),
                    DashWidgetInstance("md-telltale", "telltale-bar", 16f, 64f, 700f, 40f, 2),
                    DashWidgetInstance("md-spd", "digital-tile", 16f, 112f, 168f, 96f, 3, config = mapOf("title" to "SPEED", "binding" to "speedMps", "warnThreshold" to "95")),
                    DashWidgetInstance("md-gear", "gear-drivetrain", 192f, 112f, 156f, 144f, 4),
                    DashWidgetInstance("md-rpm", "digital-tile", 356f, 112f, 168f, 96f, 5, config = mapOf("title" to "RPM", "binding" to "rpm", "warnThreshold" to "2200")),
                    DashWidgetInstance("md-cons", "digital-tile", 532f, 112f, 184f, 96f, 6, config = mapOf("title" to "FUEL CONS", "binding" to "fuelAvgConsumptionLPerKm")),
                    DashWidgetInstance("md-air", "digital-tile", 16f, 216f, 168f, 84f, 7, config = mapOf("title" to "AIR BRAKE", "binding" to "airPressureKpa", "warnThreshold" to "5.5", "warnDirection" to "below")),
                    DashWidgetInstance("md-fuel", "digital-tile", 356f, 216f, 168f, 84f, 8, config = mapOf("title" to "FUEL", "binding" to "fuelLiters", "warnThreshold" to "80", "warnDirection" to "below")),
                    DashWidgetInstance("md-trip", "trip-job-nav", 532f, 216f, 184f, 112f, 9)
                )
            )
        )
    )

    val classicDualDial = ApexDashProfile(
        id = "classic-dual-dial",
        name = "Classic Dual-Dial Analog Cluster",
        pages = listOf(
            ApexDashPage(
                id = "analog-main",
                name = "Dual Dials",
                backgroundTexture = "brushed-metal",
                widgets = listOf(
                    DashWidgetInstance("cd-telltale", "telltale-bar", 16f, 12f, 700f, 40f, 1),
                    DashWidgetInstance("cd-speed", "analog-dial", 16f, 64f, 200f, 200f, 2, config = mapOf("title" to "SPEED", "binding" to "speedMps", "min" to "0", "max" to "140")),
                    DashWidgetInstance("cd-trip", "trip-job-nav", 228f, 64f, 260f, 112f, 3),
                    DashWidgetInstance("cd-gear", "gear-drivetrain", 228f, 184f, 260f, 96f, 4),
                    DashWidgetInstance("cd-rpm", "analog-dial", 500f, 64f, 200f, 200f, 5, DashWidgetStyle(needleColor = "#FF9900"), config = mapOf("title" to "RPM", "binding" to "rpm", "min" to "0", "max" to "2500")),
                    DashWidgetInstance("cd-air", "analog-dial", 16f, 272f, 136f, 136f, 6, config = mapOf("title" to "AIR", "binding" to "airPressureKpa", "min" to "0", "max" to "12")),
                    DashWidgetInstance("cd-fuel", "analog-dial", 564f, 272f, 136f, 136f, 7, config = mapOf("title" to "FUEL", "binding" to "fuelLiters", "min" to "0", "max" to "600"))
                )
            )
        )
    )

    val fullCabButtonBox = ApexDashProfile(
        id = "full-cab-button-box",
        name = "Full Cab Button Box (24 Switches)",
        pages = listOf(
            ApexDashPage(
                id = "cab-switches",
                name = "24 Cab Switches",
                widgets = listOf(
                    "ignition_toggle", "engine_crank", "parking_brake", "engine_brake_toggle", "retarder_up", "retarder_down",
                    "light_mode", "high_beam", "hazard", "beacon", "wipers", "air_horn",
                    "diff_lock", "truck_axle_lift", "trailer_axle_lift", "cruise_toggle", "trailer_attach", "interact",
                    "susp_front_up", "susp_front_down", "window_left_up", "window_left_down", "advisor_mode", "world_map"
                ).mapIndexed { i, actionId ->
                    val col = i % 6
                    val row = i / 6
                    val def = Ets2KeymapCatalog.byId[actionId]
                    DashWidgetInstance(
                        id = "bb-${i + 1}",
                        type = "button-switch",
                        x = 16f + col * 116f,
                        y = 16f + row * 78f,
                        w = 108f,
                        h = 70f,
                        z = i + 1,
                        config = mapOf(
                            "actionId" to actionId,
                            "label" to (def?.label ?: actionId)
                        )
                    )
                }
            )
        )
    )

    val all: List<ApexDashProfile> = listOf(modernDigital, classicDualDial, fullCabButtonBox)
}

class ApexDashLayoutStore(private val context: Context? = null) {
    private val undoStack = ArrayDeque<ApexDashProfile>()
    private val redoStack = ArrayDeque<ApexDashProfile>()
    var profile: ApexDashProfile = restoreOrDefault()
        private set

    private val _profileFlow = MutableStateFlow(profile)
    val profileFlow: StateFlow<ApexDashProfile> = _profileFlow.asStateFlow()

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    private fun pushHistory() {
        undoStack.addLast(profile)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.addLast(profile)
        profile = undoStack.removeLast()
        persist()
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.addLast(profile)
        profile = redoStack.removeLast()
        persist()
        return true
    }

    fun loadTemplate(template: ApexDashProfile) {
        pushHistory()
        profile = template
        persist()
    }

    fun importJson(rawJson: String): ApexDashValidationResult {
        val res = ApexDashValidator.validateJson(rawJson)
        if (res.ok && res.profile != null) {
            pushHistory()
            profile = res.profile
            persist()
        }
        return res
    }

    fun addWidget(pageIndex: Int, widget: DashWidgetInstance) {
        val page = profile.pages.getOrNull(pageIndex) ?: return
        if (page.widgets.size >= 64) return
        pushHistory()
        val updatedPages = profile.pages.toMutableList()
        updatedPages[pageIndex] = page.copy(widgets = page.widgets + widget)
        profile = profile.copy(pages = updatedPages)
        persist()
    }

    fun moveOrResizeWidget(pageIndex: Int, widgetId: String, x: Float, y: Float, w: Float? = null, h: Float? = null) {
        val page = profile.pages.getOrNull(pageIndex) ?: return
        val g = profile.gridSize.coerceAtLeast(4).toFloat()
        val snappedX = kotlin.math.round(x / g) * g
        val snappedY = kotlin.math.round(y / g) * g
        pushHistory()
        val updatedWidgets = page.widgets.map { item ->
            if (item.id == widgetId) {
                item.copy(
                    x = snappedX.coerceAtLeast(0f),
                    y = snappedY.coerceAtLeast(0f),
                    w = (w ?: item.w).coerceAtLeast(48f),
                    h = (h ?: item.h).coerceAtLeast(48f)
                )
            } else item
        }
        val updatedPages = profile.pages.toMutableList()
        updatedPages[pageIndex] = page.copy(widgets = updatedWidgets)
        profile = profile.copy(pages = updatedPages)
        persist()
    }

    fun updateWidgetStyleAndConfig(pageIndex: Int, widgetId: String, style: DashWidgetStyle? = null, config: Map<String, String>? = null, zDelta: Int = 0) {
        val page = profile.pages.getOrNull(pageIndex) ?: return
        pushHistory()
        val updatedWidgets = page.widgets.map { item ->
            if (item.id == widgetId) {
                item.copy(
                    style = style ?: item.style,
                    config = config ?: item.config,
                    z = (item.z + zDelta).coerceIn(0, 1000)
                )
            } else item
        }
        val updatedPages = profile.pages.toMutableList()
        updatedPages[pageIndex] = page.copy(widgets = updatedWidgets)
        profile = profile.copy(pages = updatedPages)
        persist()
    }

    fun removeWidget(pageIndex: Int, widgetId: String) {
        val page = profile.pages.getOrNull(pageIndex) ?: return
        pushHistory()
        val updatedPages = profile.pages.toMutableList()
        updatedPages[pageIndex] = page.copy(widgets = page.widgets.filterNot { it.id == widgetId })
        profile = profile.copy(pages = updatedPages)
        persist()
    }

    fun resetPage(pageIndex: Int) {
        val page = profile.pages.getOrNull(pageIndex) ?: return
        val fallback = ApexDashTemplates.all.find { it.id == profile.id }?.pages?.getOrNull(pageIndex)
        pushHistory()
        val updatedPages = profile.pages.toMutableList()
        updatedPages[pageIndex] = fallback ?: page.copy(widgets = emptyList())
        profile = profile.copy(pages = updatedPages)
        persist()
    }

    private fun persist() {
        _profileFlow.value = profile
        try {
            val prefs = context?.getSharedPreferences("apexdrive_dash_store", Context.MODE_PRIVATE) ?: return
            prefs.edit().putString("active_apexdash", ApexDashValidator.toJson(profile)).apply()
        } catch (_: Exception) {}
    }

    private fun restoreOrDefault(): ApexDashProfile {
        try {
            val prefs = context?.getSharedPreferences("apexdrive_dash_store", Context.MODE_PRIVATE)
            val raw = prefs?.getString("active_apexdash", null)
            if (!raw.isNullOrBlank()) {
                val res = ApexDashValidator.validateJson(raw)
                if (res.ok && res.profile != null) return res.profile
            }
        } catch (_: Exception) {}
        return ApexDashTemplates.modernDigital
    }
}

object CloudDashClient {
    private const val CATALOG_URL = "https://apexdrive-api.apexdrive-yudha.workers.dev/v1/dash/catalog"
    private const val SHARE_URL = "https://apexdrive-api.apexdrive-yudha.workers.dev/v1/dash/share"

    suspend fun fetchCatalog(): List<ApexDashProfile> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(CATALOG_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode !in 200..299) return@withContext ApexDashTemplates.all
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(raw).optJSONArray("templates") ?: return@withContext ApexDashTemplates.all
            val out = mutableListOf<ApexDashProfile>()
            for (i in 0 until arr.length()) {
                val res = ApexDashValidator.validateJson(arr.getJSONObject(i).toString())
                if (res.ok && res.profile != null) out += res.profile
            }
            out.ifEmpty { ApexDashTemplates.all }
        } catch (_: Exception) {
            ApexDashTemplates.all
        }
    }

    suspend fun fetchDashFromUrl(urlStr: String): ApexDashValidationResult = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode !in 200..299) {
                return@withContext ApexDashValidationResult(false, errors = listOf("HTTP ${conn.responseCode}"))
            }
            ApexDashValidator.validateJson(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            ApexDashValidationResult(false, errors = listOf(e.message ?: "Download failed"))
        }
    }

    suspend fun shareProfile(profile: ApexDashProfile): String? = withContext(Dispatchers.IO) {
        try {
            val json = ApexDashValidator.toJson(profile)
            val conn = (URL(SHARE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 6000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return@withContext null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(resp).optString("url").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
