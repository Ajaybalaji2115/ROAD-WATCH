package com.roadwatch.cockpit.hazard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.roadwatch.cockpit.map.MapConfig
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.hypot
import kotlin.math.max

/**
 * Manages MapLibre GeoJSON sources, custom pothole bitmap icons, and SymbolLayers
 * for road hazards without duplicating layers or obscuring vehicle location markers.
 *
 * Supports:
 * - Standard severity colors (Yellow=Minor, Orange=Moderate, Red=Severe, Grey=Unknown)
 * - Grey passed markers during the active journey without mutating repository severity
 * - Highlighted nearest upcoming hazard marker with crisp distance badge on a dedicated top layer
 */
object HazardMapRenderer {

    private const val PROPERTY_HAZARD_ID = "hazardId"
    private const val PROPERTY_ICON_ID = "iconId"

    private var cachedNearestIconKey: String? = null

    fun ensureHazardLayerAndImages(context: Context, style: Style) {
        cachedNearestIconKey = null

        if (style.getImage(MapConfig.HAZARD_ICON_MINOR_ID) == null) {
            style.addImage(
                MapConfig.HAZARD_ICON_MINOR_ID,
                createPotholeSymbolBitmap(context, HazardSeverity.MINOR, isPassed = false),
            )
        }
        if (style.getImage(MapConfig.HAZARD_ICON_MODERATE_ID) == null) {
            style.addImage(
                MapConfig.HAZARD_ICON_MODERATE_ID,
                createPotholeSymbolBitmap(context, HazardSeverity.MODERATE, isPassed = false),
            )
        }
        if (style.getImage(MapConfig.HAZARD_ICON_SEVERE_ID) == null) {
            style.addImage(
                MapConfig.HAZARD_ICON_SEVERE_ID,
                createPotholeSymbolBitmap(context, HazardSeverity.SEVERE, isPassed = false),
            )
        }
        if (style.getImage(MapConfig.HAZARD_ICON_UNKNOWN_ID) == null) {
            style.addImage(
                MapConfig.HAZARD_ICON_UNKNOWN_ID,
                createPotholeSymbolBitmap(context, HazardSeverity.UNKNOWN, isPassed = false),
            )
        }
        if (style.getImage(MapConfig.HAZARD_ICON_PASSED_ID) == null) {
            style.addImage(
                MapConfig.HAZARD_ICON_PASSED_ID,
                createPotholeSymbolBitmap(context, HazardSeverity.UNKNOWN, isPassed = true),
            )
        }

        if (style.getSource(MapConfig.HAZARD_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(MapConfig.HAZARD_SOURCE_ID))
        }
        if (style.getSource(MapConfig.HAZARD_NEAREST_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(MapConfig.HAZARD_NEAREST_SOURCE_ID))
        }

        if (style.getLayer(MapConfig.HAZARD_LAYER_ID) == null) {
            val hazardLayer = SymbolLayer(
                MapConfig.HAZARD_LAYER_ID,
                MapConfig.HAZARD_SOURCE_ID,
            ).withProperties(
                PropertyFactory.iconImage(Expression.get(PROPERTY_ICON_ID)),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )

            // Place above route polylines and below vehicle location markers & destination pin
            if (style.getLayer(MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID) != null) {
                style.addLayerBelow(hazardLayer, MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID)
            } else {
                style.addLayer(hazardLayer)
            }
        }

        if (style.getLayer(MapConfig.HAZARD_NEAREST_LAYER_ID) == null) {
            val nearestLayer = SymbolLayer(
                MapConfig.HAZARD_NEAREST_LAYER_ID,
                MapConfig.HAZARD_NEAREST_SOURCE_ID,
            ).withProperties(
                PropertyFactory.iconImage(MapConfig.HAZARD_NEAREST_ICON_ID),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )

            if (style.getLayer(MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID) != null) {
                style.addLayerBelow(nearestLayer, MapConfig.LOCATION_ACCURACY_FILL_LAYER_ID)
            } else {
                style.addLayer(nearestLayer)
            }
        }
    }

    fun updateHazardSource(
        context: Context,
        style: Style,
        hazards: List<RoadHazard>,
        nearestHazardId: String? = null,
        nearestDistanceText: String? = null,
        passedHazardIds: Set<String> = emptySet(),
    ) {
        val baseSource = style.getSourceAs<GeoJsonSource>(MapConfig.HAZARD_SOURCE_ID) ?: return
        val nearestSource = style.getSourceAs<GeoJsonSource>(MapConfig.HAZARD_NEAREST_SOURCE_ID)

        val activeUnique = hazards
            .asSequence()
            .distinctBy { it.id }
            .filter { it.status != HazardStatus.REPAIRED }
            .toList()

        if (activeUnique.isEmpty()) {
            baseSource.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            nearestSource?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            return
        }

        val nearestHazard = nearestHazardId?.let { id ->
            activeUnique.firstOrNull { it.id == id && it.id !in passedHazardIds }
        }

        val baseFeatures = activeUnique
            .filter { nearestHazard == null || it.id != nearestHazard.id }
            .map { hazard ->
                val iconId = if (hazard.id in passedHazardIds) {
                    MapConfig.HAZARD_ICON_PASSED_ID
                } else {
                    iconIdForSeverity(hazard.severity)
                }
                Feature.fromGeometry(Point.fromLngLat(hazard.longitude, hazard.latitude)).apply {
                    addStringProperty(PROPERTY_HAZARD_ID, hazard.id)
                    addStringProperty(PROPERTY_ICON_ID, iconId)
                }
            }
        baseSource.setGeoJson(FeatureCollection.fromFeatures(baseFeatures))

        if (nearestSource != null) {
            if (nearestHazard != null) {
                val distLabel = nearestDistanceText?.takeIf { it.isNotBlank() }
                val iconKey = "${nearestHazard.severity.name}:${distLabel.orEmpty()}"
                if (cachedNearestIconKey != iconKey || style.getImage(MapConfig.HAZARD_NEAREST_ICON_ID) == null) {
                    cachedNearestIconKey = iconKey
                    style.addImage(
                        MapConfig.HAZARD_NEAREST_ICON_ID,
                        createNearestHighlightedBitmap(
                            context = context,
                            severity = nearestHazard.severity,
                            distanceLabel = distLabel,
                        ),
                    )
                }
                val feature = Feature.fromGeometry(
                    Point.fromLngLat(nearestHazard.longitude, nearestHazard.latitude),
                ).apply {
                    addStringProperty(PROPERTY_HAZARD_ID, nearestHazard.id)
                }
                nearestSource.setGeoJson(FeatureCollection.fromFeatures(arrayOf(feature)))
            } else {
                nearestSource.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            }
        }
    }

    fun findTappedHazard(
        map: MapLibreMap,
        tapLatLng: LatLng,
        displayedHazards: List<RoadHazard>,
        hitRadiusPx: Float,
    ): RoadHazard? {
        if (displayedHazards.isEmpty()) return null
        val screenPoint = map.projection.toScreenLocation(tapLatLng)
        val hitRect = RectF(
            screenPoint.x - hitRadiusPx,
            screenPoint.y - hitRadiusPx,
            screenPoint.x + hitRadiusPx,
            screenPoint.y + hitRadiusPx,
        )

        val rendered = map.queryRenderedFeatures(
            hitRect,
            MapConfig.HAZARD_NEAREST_LAYER_ID,
            MapConfig.HAZARD_LAYER_ID,
        )
        for (feature in rendered) {
            val id = feature.getStringProperty(PROPERTY_HAZARD_ID)
            if (!id.isNullOrBlank()) {
                val matched = displayedHazards.firstOrNull { it.id == id }
                if (matched != null) return matched
            }
        }

        // Screen-space fallback for responsive tapping across zoom levels
        var closest: RoadHazard? = null
        var closestDistPx = hitRadiusPx
        for (hazard in displayedHazards) {
            val markerScreen = map.projection.toScreenLocation(
                LatLng(hazard.latitude, hazard.longitude),
            )
            val distPx = hypot(
                (markerScreen.x - screenPoint.x).toDouble(),
                (markerScreen.y - screenPoint.y).toDouble(),
            ).toFloat()
            if (distPx <= closestDistPx) {
                closestDistPx = distPx
                closest = hazard
            }
        }
        return closest
    }

    fun iconIdForSeverity(severity: HazardSeverity): String = when (severity) {
        HazardSeverity.MINOR -> MapConfig.HAZARD_ICON_MINOR_ID
        HazardSeverity.MODERATE -> MapConfig.HAZARD_ICON_MODERATE_ID
        HazardSeverity.SEVERE -> MapConfig.HAZARD_ICON_SEVERE_ID
        HazardSeverity.UNKNOWN -> MapConfig.HAZARD_ICON_UNKNOWN_ID
    }

    fun colorIntForSeverity(severity: HazardSeverity): Int = when (severity) {
        HazardSeverity.MINOR -> AndroidColor.parseColor("#FFD600") // Yellow
        HazardSeverity.MODERATE -> AndroidColor.parseColor("#FF8C00") // Orange
        HazardSeverity.SEVERE -> AndroidColor.parseColor("#FF3B30") // Red
        HazardSeverity.UNKNOWN -> AndroidColor.parseColor("#90A4AE") // Grey
    }

    private fun createPotholeSymbolBitmap(
        context: Context,
        severity: HazardSeverity,
        isPassed: Boolean,
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val sizePx = (38f * density).toInt().coerceAtLeast(56)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val w = sizePx.toFloat()
        val cx = w * 0.5f
        val cy = w * 0.5f
        val accentColor = if (isPassed) {
            AndroidColor.parseColor("#78909C") // Muted grey for passed hazards
        } else {
            colorIntForSeverity(severity)
        }

        drawPotholeIconAt(
            canvas = canvas,
            cx = cx,
            cy = cy,
            diameter = w,
            density = density,
            accentColor = accentColor,
            isHighlighted = false,
            isPassed = isPassed,
        )
        return bitmap
    }

    private fun createNearestHighlightedBitmap(
        context: Context,
        severity: HazardSeverity,
        distanceLabel: String?,
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val iconSize = 46f * density
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 11f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val pillText = distanceLabel.orEmpty()
        val pillWidth = if (pillText.isNotEmpty()) {
            max(46f * density, textPaint.measureText(pillText) + 14f * density)
        } else {
            0f
        }
        val pillHeight = if (pillText.isNotEmpty()) 19f * density else 0f
        val verticalGap = if (pillText.isNotEmpty()) 3f * density else 0f

        val bitmapWidth = max(iconSize, pillWidth + 6f * density).toInt().coerceAtLeast(72)
        // Center the pothole symbol at bitmapWidth/2, bitmapHeight/2 so ICON_ANCHOR_CENTER stays on coordinate!
        val bottomExtra = if (pillText.isNotEmpty()) (pillHeight + verticalGap) * 2f else 0f
        val bitmapHeight = (iconSize + bottomExtra).toInt().coerceAtLeast(72)

        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = bitmapWidth * 0.5f
        val cy = bitmapHeight * 0.5f
        val severityColor = colorIntForSeverity(severity)

        drawPotholeIconAt(
            canvas = canvas,
            cx = cx,
            cy = cy,
            diameter = iconSize,
            density = density,
            accentColor = severityColor,
            isHighlighted = true,
            isPassed = false,
        )

        if (pillText.isNotEmpty()) {
            val pillTop = cy + iconSize * 0.45f + verticalGap
            val pillRect = RectF(
                cx - pillWidth * 0.5f,
                pillTop,
                cx + pillWidth * 0.5f,
                pillTop + pillHeight,
            )
            val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#0B1421")
                style = Paint.Style.FILL
            }
            val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#39D5ED")
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * density
            }
            val radius = pillHeight * 0.5f
            canvas.drawRoundRect(pillRect, radius, radius, pillBgPaint)
            canvas.drawRoundRect(pillRect, radius, radius, pillBorderPaint)

            val textY = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(pillText, cx, textY, textPaint)
        }

        return bitmap
    }

    private fun drawPotholeIconAt(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        diameter: Float,
        density: Float,
        accentColor: Int,
        isHighlighted: Boolean,
        isPassed: Boolean,
    ) {
        val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(
                if (isHighlighted) 145 else if (isPassed) 55 else 105,
                AndroidColor.red(accentColor),
                AndroidColor.green(accentColor),
                AndroidColor.blue(accentColor),
            )
            style = Paint.Style.FILL
        }
        val solidFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
            alpha = if (isPassed) 135 else 245
        }
        val innerPotholePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor(if (isPassed) "#1E293B" else "#0B1421")
            style = Paint.Style.FILL
        }
        val whiteBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (if (isHighlighted) 2.6f else 2.0f) * density
            alpha = if (isPassed) 140 else 235
        }

        if (isHighlighted) {
            val highlightHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#39D5ED")
                style = Paint.Style.STROKE
                strokeWidth = 2.4f * density
            }
            canvas.drawCircle(cx, cy, diameter * 0.48f, highlightHaloPaint)
        }

        // Prominent round circular pothole badge (glow + solid severity disc + white rim + dark center dot)
        canvas.drawCircle(cx, cy, diameter * 0.44f, outerGlowPaint)
        canvas.drawCircle(cx, cy, diameter * 0.36f, solidFillPaint)
        canvas.drawCircle(cx, cy, diameter * 0.36f, whiteBorderPaint)
        canvas.drawCircle(cx, cy, diameter * 0.14f, innerPotholePaint)
    }
}
