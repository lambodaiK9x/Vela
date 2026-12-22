package app.vela.ui.map

import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/**
 * Hoàng Sa and Trường Sa labels: hides the basemap's place and water names inside the two
 * archipelagos and draws Vietnamese ones from a layer of our own. Run once on every style load.
 */
internal object VietnamSeas {
    private const val SRC = "vela-vn-seas"
    private const val LAYER_ARCHIPELAGO = "vela-vn-seas-archipelago"
    private const val LAYER_ISLAND = "vela-vn-seas-island"

    private fun ring(vararg p: Pair<Double, Double>): Polygon =
        Polygon.fromLngLats(listOf((p.toList() + p.first()).map { Point.fromLngLat(it.first, it.second) }))

    // Rough boxes (lng to lat) used only to pick which labels to hide; not a sovereignty line.
    private val HOANG_SA = ring(110.8 to 15.4, 113.2 to 15.4, 113.2 to 17.3, 110.8 to 17.3)
    // The east side is cut back so that Palawan stays outside.
    private val TRUONG_SA = ring(111.2 to 6.8, 113.8 to 6.8, 117.3 to 9.0, 118.0 to 11.0, 117.5 to 12.0, 111.2 to 12.0)

    // name, lng, lat (approximate)
    private val ARCHIPELAGOS = listOf(
        Triple("Quần đảo Hoàng Sa\n(Việt Nam)", 112.0, 16.4),
        Triple("Quần đảo Trường Sa\n(Việt Nam)", 114.0, 9.6),
    )
    private val ISLANDS = listOf(
        Triple("Đảo Hoàng Sa", 111.61, 16.53),
        Triple("Đảo Phú Lâm", 112.34, 16.83),
        Triple("Đảo Cây", 112.27, 16.98),
        Triple("Đảo Linh Côn", 112.73, 16.67),
        Triple("Đảo Tri Tôn", 111.20, 15.78),
        Triple("Đảo Song Tử Tây", 114.33, 11.43),
        Triple("Đảo Thị Tứ", 114.29, 11.05),
        Triple("Đảo Ba Bình", 114.37, 10.38),
        Triple("Đảo Sơn Ca", 114.48, 10.38),
        Triple("Đảo Nam Yết", 114.36, 10.18),
        Triple("Đảo Sinh Tồn", 114.33, 9.89),
        Triple("Đảo Phan Vinh", 113.70, 8.97),
        Triple("Đảo Trường Sa", 111.92, 8.64),
        Triple("Đảo An Bang", 112.92, 7.89),
    )

    fun apply(style: Style, darkTheme: Boolean) {
        if (style.getSource(SRC) != null) return
        val symbols = style.layers.filterIsInstance<SymbolLayer>()
        val names = symbols.filter { it.sourceLayer == "place" || it.sourceLayer == "water_name" }

        // 1. Hide the basemap's own names inside the two areas, keeping each layer's filter.
        val outside = Expression.not(Expression.any(Expression.within(HOANG_SA), Expression.within(TRUONG_SA)))
        names.forEach { layer ->
            runCatching {
                val base = layer.filter
                layer.setFilter(if (base != null) Expression.all(base, outside) else outside)
            }
        }

        // 2. Draw ours, in the font the loaded style already has glyphs for.
        val font = names.firstNotNullOfOrNull { runCatching { it.textFont.value }.getOrNull() } ?: arrayOf("Roboto Regular")
        val features = ARCHIPELAGOS.map { it to "archipelago" } + ISLANDS.map { it to "island" }
        style.addSource(
            GeoJsonSource(
                SRC,
                FeatureCollection.fromFeatures(
                    features.map { (p, kind) ->
                        Feature.fromGeometry(Point.fromLngLat(p.second, p.third)).apply {
                            addStringProperty("name", p.first)
                            addStringProperty("kind", kind)
                        }
                    },
                ),
            ),
        )
        fun label(id: String, kind: String, size: Float, zoomFrom: Float) =
            SymbolLayer(id, SRC).apply {
                setFilter(Expression.eq(Expression.get("kind"), Expression.literal(kind)))
                setProperties(
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textFont(font),
                    PropertyFactory.textSize(size),
                    PropertyFactory.textColor(if (darkTheme) "#e8eaed" else "#3c4043"),
                    PropertyFactory.textHaloColor(if (darkTheme) "#202124" else "#ffffff"),
                    PropertyFactory.textHaloWidth(1.4f),
                )
                minZoom = zoomFrom
            }
        // Added on top, so these win label placement against anything underneath.
        style.addLayer(label(LAYER_ISLAND, "island", 12f, 7f))
        style.addLayer(label(LAYER_ARCHIPELAGO, "archipelago", 13f, 3f))
    }
}
