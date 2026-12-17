package dev.saberahmilab.urbanexplorer.domain

object UeProtocol {
    const val APP_ID = "urbanexplorer"
    const val DEFAULT_PORT = 8709

    const val T_URBAN_SELECTION = "urban.selection"
    const val T_URBAN_STATS = "urban.stats"

    fun bridgeUrl(port: Int) = "ws://127.0.0.1:$port/bridge"
}

/** POIカテゴリ */
enum class PoiCategory(val ja: String, val icon: String) {
    PUBLIC_FACILITY("公共施設", "🏛"),
    WIFI("Wi-Fi", "📶"),
    MEDICAL("医療", "🏥"),
    BUS_STOP("バス停", "🚌"),
    PARK("公園", "🌳"),
}

/** POIアイテム */
data class PoiItem(
    val id: String,
    val name: String,
    val category: PoiCategory,
    val lat: Double,
    val lon: Double,
    val datasetDate: String,
    val license: String,
    val qualityFlags: Set<String> = emptySet(),
)

/** 選択中のPOI情報 */
data class PoiSelection(
    val poi: PoiItem,
    val distanceM: Double,
    val positionAccuracyM: Double,
)
