package com.obdmeter.nav

/** Web 版ではナビゲーションは使えない (Android 版のみ) */
actual object NavService {
    actual fun unavailableReason(): String? = "ナビゲーションは Android 版で使えます"
    actual suspend fun searchPlaces(query: String, near: GeoPoint?): List<NavPlace> = emptyList()
    actual suspend fun computeRoutes(from: GeoPoint, to: GeoPoint, options: RouteOptions): List<NavRoute> = emptyList()
    actual fun speak(text: String) {}
}
