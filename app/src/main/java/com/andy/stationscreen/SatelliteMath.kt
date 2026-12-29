package com.andy.stationscreen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.log
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

// Web Mercator (EPSG:3857) / XYZ 瓦片小地图的纯数学实现（与站点 satellite_map.js 一一对应）。
// 卫星底图仅更换背景；站点经纬度是近似演示坐标，连线是站点间直线示意，列车标记仍是本地推演。

data class MapView(val lat: Double, val lon: Double, val zoom: Double)

data class MapTile(
    val z: Int,
    val x: Int,
    val y: Int,
    val key: String,
    val left: Double,
    val top: Double,
    val size: Double,
    val url: String
)

object SatelliteMath {
    const val TILE_SIZE = 256.0
    const val MIN_ZOOM = 3.0
    const val MAX_ZOOM = 18.0
    const val MAX_LAT = 85.05112878
    const val TILE_BASE = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile"
    const val ATTRIBUTION = "Tiles © Esri — Source: Esri, Vantor, Earthstar Geographics, and the GIS User Community"
    const val SOURCE_LABEL = "Esri World Imagery"

    private fun clamp(v: Double, lo: Double, hi: Double) = min(hi, max(lo, v))

    private fun worldSize(zoom: Double) = TILE_SIZE * 2.0.pow(zoom)

    fun clampLat(lat: Double) = clamp(lat, -MAX_LAT, MAX_LAT)

    fun clampZoom(zoom: Double) = clamp(if (zoom.isFinite()) zoom else MIN_ZOOM, MIN_ZOOM, MAX_ZOOM)

    fun lonToWorldX(lon: Double, zoom: Double): Double = (lon + 180.0) / 360.0 * worldSize(zoom)

    fun latToWorldY(lat: Double, zoom: Double): Double {
        val rad = clampLat(lat) * PI / 180.0
        return (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / PI) / 2.0 * worldSize(zoom)
    }

    fun unproject(x: Double, y: Double, zoom: Double): Pair<Double, Double> {
        val size = worldSize(zoom)
        var lon = x / size * 360.0 - 180.0
        lon = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        val n = PI - 2.0 * PI * y / size
        val lat = 180.0 / PI * atan(sinh(n))
        return Pair(clamp(lat, -MAX_LAT, MAX_LAT), lon)
    }

    fun tileUrl(z: Int, x: Int, y: Int) = "$TILE_BASE/$z/$y/$x"

    fun latLonToScreen(
        lat: Double, lon: Double, view: MapView, width: Double, height: Double
    ): Pair<Double, Double> {
        val cx = lonToWorldX(view.lon, view.zoom)
        val cy = latToWorldY(view.lat, view.zoom)
        val x = lonToWorldX(lon, view.zoom) - cx + width / 2.0
        val y = latToWorldY(lat, view.zoom) - cy + height / 2.0
        return Pair(x, y)
    }

    fun tilesForView(view: MapView, width: Double, height: Double): List<MapTile> {
        if (!(width > 0) || !(height > 0)) return emptyList()
        val z = round(clampZoom(view.zoom)).toInt()
        val n = 2.0.pow(z)
        val zoomClamped = clampZoom(view.zoom)
        val tileSize = TILE_SIZE * 2.0.pow(zoomClamped - z)
        val left = lonToWorldX(view.lon, view.zoom) - width / 2.0
        val top = latToWorldY(view.lat, view.zoom) - height / 2.0
        val tx0 = floor(left / tileSize).toInt()
        val tx1 = floor((left + width - 1) / tileSize).toInt()
        val ty0 = max(0, floor(top / tileSize).toInt())
        val ty1 = min((n - 1).toInt(), floor((top + height - 1) / tileSize).toInt())
        val tiles = ArrayList<MapTile>()
        for (ty in ty0..ty1) {
            for (tx in tx0..tx1) {
                val x = (((tx % n.toInt()) + n.toInt()) % n.toInt())
                tiles.add(
                    MapTile(
                        z = z, x = x, y = ty, key = "$z/$x/$ty",
                        left = tx * tileSize - left,
                        top = ty * tileSize - top,
                        size = tileSize,
                        url = tileUrl(z, x, ty)
                    )
                )
            }
        }
        return tiles
    }

    fun fitBounds(
        points: List<Pair<Double, Double>>,
        width: Double, height: Double, padX: Double = 56.0, padY: Double = 56.0
    ): MapView {
        val pts = points.filter { it.first.isFinite() && it.second.isFinite() }
        if (pts.isEmpty()) return MapView(0.0, 0.0, MIN_ZOOM)
        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        var minLon = Double.MAX_VALUE
        var maxLon = -Double.MAX_VALUE
        for ((lat, lon) in pts) {
            val la = clampLat(lat)
            minLat = min(minLat, la); maxLat = max(maxLat, la)
            minLon = min(minLon, lon); maxLon = max(maxLon, lon)
        }
        val availW = max(1.0, width - 2 * padX)
        val availH = max(1.0, height - 2 * padY)
        val x0 = lonToWorldX(minLon, 0.0)
        val x1 = lonToWorldX(maxLon, 0.0)
        val y0 = latToWorldY(maxLat, 0.0)
        val y1 = latToWorldY(minLat, 0.0)
        val spanX = max(1e-9, x1 - x0)
        val spanY = max(1e-9, y1 - y0)
        val scale = min(availW / spanX, availH / spanY)
        var zoom = log2(scale)
        zoom = clampZoom(floor(zoom * 1000.0 + 1e-9) / 1000.0)
        if (abs(x1 - x0) < 1e-9 && abs(y1 - y0) < 1e-9) zoom = MAX_ZOOM
        val (cLat, cLon) = unproject((x0 + x1) / 2.0, (y0 + y1) / 2.0, 0.0)
        return MapView(round(cLat * 1e6) / 1e6, round(cLon * 1e6) / 1e6, zoom)
    }

    fun panView(view: MapView, dx: Double, dy: Double): MapView {
        val z = clampZoom(view.zoom)
        val cx = lonToWorldX(view.lon, z) - dx
        val cy = latToWorldY(view.lat, z) - dy
        val (lat, lon) = unproject(cx, cy, z)
        return MapView(lat, lon, z)
    }

    fun zoomView(view: MapView, delta: Double, anchorX: Double, anchorY: Double, width: Double, height: Double): MapView {
        val z0 = clampZoom(view.zoom)
        val z1 = clampZoom(z0 + delta)
        if (z1 == z0) return MapView(view.lat, view.lon, z0)
        val s0 = worldSize(z0)
        val s1 = worldSize(z1)
        val nx = (lonToWorldX(view.lon, z0) + anchorX - width / 2.0) / s0
        val ny = (latToWorldY(view.lat, z0) + anchorY - height / 2.0) / s0
        val (lat, lon) = unproject(nx * s1 - anchorX + width / 2.0, ny * s1 - anchorY + height / 2.0, z1)
        return MapView(lat, lon, z1)
    }

    fun zoomLabel(zoom: Double): String {
        val z = clampZoom(zoom)
        return if (z == floor(z)) "z${"%.1f".format(z)}" else "z" + "%.2f".format(z).trimEnd('0')
    }
}
