package dev.saberahmilab.urbanexplorer.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * POI検索・位置管理ドメインエンジン。
 * 距離計算はHaversine（直線距離）のみ。
 * 方位・視線推定は一切行わない。
 */
class UeEngine {
    private val _pois = mutableListOf<PoiItem>()
    private var currentLat: Double = Double.NaN
    private var currentLon: Double = Double.NaN
    private var positionAccuracyM: Double = Double.NaN
    private var activeCategories: Set<PoiCategory> = PoiCategory.entries.toSet()
    private var _selected: PoiSelection? = null

    val selected: PoiSelection? get() = _selected
    val pois: List<PoiItem> get() = _pois.toList()
    val hasPosition: Boolean get() = !currentLat.isNaN() && !currentLon.isNaN()

    /** GPS位置を更新する */
    fun updatePosition(lat: Double, lon: Double, accuracyM: Double) {
        currentLat = lat
        currentLon = lon
        positionAccuracyM = accuracyM
        refreshSelection()
    }

    /** カテゴリフィルタを更新する */
    fun setCategories(categories: Set<PoiCategory>) {
        activeCategories = categories
        refreshSelection()
    }

    /** POIリストを置き換える */
    fun setPois(pois: List<PoiItem>) {
        _pois.clear()
        _pois.addAll(pois)
        refreshSelection()
    }

    /** 最近傍POIを選択する。位置がない場合は null になる。 */
    private fun refreshSelection() {
        if (!hasPosition) { _selected = null; return }
        val nearest = _pois
            .filter { it.category in activeCategories }
            .minByOrNull { haversineM(currentLat, currentLon, it.lat, it.lon) }
        _selected = nearest?.let { poi ->
            PoiSelection(
                poi = poi,
                distanceM = haversineM(currentLat, currentLon, poi.lat, poi.lon),
                positionAccuracyM = positionAccuracyM,
            )
        }
    }

    /** Haversine公式による直線距離（メートル）。方位は計算しない。 */
    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }

    /** 選択中POIのPCへの送信ペイロード */
    fun selectionPayload(poiId: String, distanceM: Double, accuracyM: Double) =
        kotlinx.serialization.json.buildJsonObject {
            put("poiId", kotlinx.serialization.json.JsonPrimitive(poiId))
            put("distanceM", kotlinx.serialization.json.JsonPrimitive(distanceM))
            put("distanceType", kotlinx.serialization.json.JsonPrimitive("straight"))
            put("positionAccuracyM", kotlinx.serialization.json.JsonPrimitive(accuracyM))
        }

    /** デモ用: 東京の代表的なPOIを投入する */
    fun loadDemo() {
        setPois(listOf(
            PoiItem("p1", "新宿中央公園", PoiCategory.PARK, 35.6896, 139.6922, "2024-01", "CC BY 4.0"),
            PoiItem("p2", "新宿区役所", PoiCategory.PUBLIC_FACILITY, 35.6938, 139.7036, "2024-01", "CC BY 4.0"),
            PoiItem("p3", "新宿バスタ", PoiCategory.BUS_STOP, 35.6873, 139.7029, "2024-01", "CC BY 4.0"),
            PoiItem("p4", "都立新宿病院", PoiCategory.MEDICAL, 35.6947, 139.7015, "2024-01", "CC BY 4.0"),
            PoiItem("p5", "新宿Wi-Fiスポット", PoiCategory.WIFI, 35.6900, 139.7000, "2024-01", "CC BY 4.0"),
        ))
        // デモ用の位置（新宿駅付近）
        updatePosition(35.6896, 139.7006, 10.0)
    }
}
