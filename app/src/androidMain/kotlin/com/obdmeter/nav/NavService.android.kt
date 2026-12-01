package com.obdmeter.nav

import android.content.Context
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * 目的地の検索 (Places API (New) の Text Search) と経路 (Routes API)。キーは地図と同じ Google マップの API キー
 * (Android アプリに制限したキーで使えるよう、パッケージ名と署名の SHA-1 をヘッダーで送る)
 */
actual object NavService {
    private var context: Context? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    /** 地図を表示したときに呼ぶ */
    fun init(c: Context) {
        if (context != null) return
        context = c.applicationContext
    }

    private fun key(): String = context?.let { c ->
        runCatching {
            @Suppress("DEPRECATION")
            c.packageManager.getApplicationInfo(c.packageName, PackageManager.GET_META_DATA).metaData?.getString("com.google.android.geo.API_KEY")
        }.getOrNull()
    }.orEmpty()

    /** 署名の SHA-1 (コロンなしの 16 進) */
    private val certSha1: String by lazy {
        val c = context ?: return@lazy ""
        runCatching {
            @Suppress("DEPRECATION")
            val sig = if (android.os.Build.VERSION.SDK_INT >= 28)
                c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
            else c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
            MessageDigest.getInstance("SHA-1").digest(sig!!.toByteArray()).joinToString("") { "%02X".format(it) }
        }.getOrDefault("")
    }

    actual fun unavailableReason(): String? = when {
        context == null -> "地図を表示してから使ってください"
        key().isBlank() -> "Google マップの API キーが設定されていません"
        else -> null
    }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun post(url: String, fieldMask: String, body: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("X-Goog-Api-Key", key())
            c.setRequestProperty("X-Goog-FieldMask", fieldMask)
            context?.let { c.setRequestProperty("X-Android-Package", it.packageName) }
            c.setRequestProperty("X-Android-Cert", certSha1)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull()
                throw IllegalStateException("Google の応答 $code: ${msg ?: text.take(200)}")
            }
            json.parseToJsonElement(text).jsonObject
        } finally { c.disconnect() }
    }

    actual suspend fun searchPlaces(query: String, near: GeoPoint?): List<NavPlace> {
        val body = buildJsonObject {
            put("textQuery", query)
            put("languageCode", "ja")
            put("regionCode", "JP")
            put("pageSize", 10)
            if (near != null) putJsonObject("locationBias") {
                putJsonObject("circle") {
                    putJsonObject("center") { put("latitude", near.lat); put("longitude", near.lng) }
                    put("radius", 50000.0)
                }
            }
        }
        val r = post("https://places.googleapis.com/v1/places:searchText", "places.displayName,places.formattedAddress,places.location", body)
        return (r["places"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e.jsonObject
            val loc = o["location"]?.jsonObject ?: return@mapNotNull null
            NavPlace(
                o["displayName"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: "",
                o["formattedAddress"]?.jsonPrimitive?.contentOrNull ?: "",
                GeoPoint(loc["latitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null, loc["longitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null),
            )
        }
    }

    actual suspend fun computeRoutes(from: GeoPoint, to: GeoPoint, options: RouteOptions): List<NavRoute> {
        fun wp(p: GeoPoint) = buildJsonObject { putJsonObject("location") { putJsonObject("latLng") { put("latitude", p.lat); put("longitude", p.lng) } } }
        val body = buildJsonObject {
            put("origin", wp(from))
            put("destination", wp(to))
            put("travelMode", "DRIVE")
            put("routingPreference", "TRAFFIC_AWARE")
            put("computeAlternativeRoutes", true)
            put("languageCode", "ja")
            put("units", "METRIC")
            putJsonObject("routeModifiers") { put("avoidTolls", options.avoidTolls); put("avoidHighways", options.avoidHighways) }
        }
        val mask = "routes.duration,routes.distanceMeters,routes.description,routes.polyline.encodedPolyline," +
            "routes.legs.steps.distanceMeters,routes.legs.steps.navigationInstruction,routes.legs.steps.startLocation,routes.legs.steps.endLocation," +
            "routes.travelAdvisory.tollInfo"
        val r = post("https://routes.googleapis.com/directions/v2:computeRoutes", mask, body)
        fun ll(o: JsonObject?): GeoPoint? {
            val l = o?.get("latLng")?.jsonObject ?: return null
            return GeoPoint(l["latitude"]?.jsonPrimitive?.doubleOrNull ?: return null, l["longitude"]?.jsonPrimitive?.doubleOrNull ?: return null)
        }
        return (r["routes"] as? JsonArray).orEmpty().map { e ->
            val o = e.jsonObject
            val steps = (o["legs"] as? JsonArray).orEmpty().flatMap { leg -> (leg.jsonObject["steps"] as? JsonArray).orEmpty() }.mapNotNull { st ->
                val so = st.jsonObject
                val ni = so["navigationInstruction"]?.jsonObject
                NavStep(
                    ni?.get("instructions")?.jsonPrimitive?.contentOrNull ?: "",
                    ni?.get("maneuver")?.jsonPrimitive?.contentOrNull ?: "STRAIGHT",
                    so["distanceMeters"]?.jsonPrimitive?.intOrNull ?: 0,
                    ll(so["startLocation"]?.jsonObject) ?: return@mapNotNull null,
                    ll(so["endLocation"]?.jsonObject) ?: return@mapNotNull null,
                )
            }
            NavRoute(
                description = o["description"]?.jsonPrimitive?.contentOrNull ?: "",
                distanceM = o["distanceMeters"]?.jsonPrimitive?.intOrNull ?: 0,
                durationS = o["duration"]?.jsonPrimitive?.contentOrNull?.removeSuffix("s")?.toDoubleOrNull()?.toInt() ?: 0,
                points = Navigator.decodePolyline(o["polyline"]?.jsonObject?.get("encodedPolyline")?.jsonPrimitive?.contentOrNull ?: ""),
                steps = steps,
                hasTolls = o["travelAdvisory"]?.jsonObject?.get("tollInfo") != null,
            )
        }
    }

    actual fun speak(text: String) {
        val c = context ?: return
        val t = tts
        if (t == null) {
            tts = TextToSpeech(c) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) { tts?.language = Locale.JAPAN; tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "nav") }
            }
            return
        }
        if (ttsReady) t.speak(text, TextToSpeech.QUEUE_ADD, null, "nav")
    }
}
