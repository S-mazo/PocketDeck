package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Base64
import android.util.LruCache
import android.util.Xml
import androidx.core.graphics.PathParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

internal object WebDeckIcons {
    private const val size = 64
    private const val prefix = "web:"
    private val identifier = Regex("[a-z0-9][a-z0-9-]{0,34}:[a-z0-9][a-z0-9-]{0,75}")
    private val host = "https://api.iconify.design/".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()
    private val io = Dispatchers.IO.limitedParallelism(4)
    private val previews = LruCache<String, Bitmap>(96)

    fun storedId(key: String?): String? = split(key)?.first

    fun storedBitmap(key: String?): Bitmap? {
        val (_, payload) = split(key) ?: return null
        return runCatching {
            val data = Base64.decode(payload, Base64.NO_WRAP)
            require(data.size in 24..20_000)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            require(bounds.outMimeType == "image/png" && bounds.outWidth == size && bounds.outHeight == size)
            BitmapFactory.decodeByteArray(data, 0, data.size)
        }.getOrNull()
    }

    private fun split(key: String?): Pair<String, String>? {
        if (key == null || !key.startsWith(prefix) || key.length > 28_000) return null
        val id = key.substringAfter(prefix).substringBefore('|')
        val payload = key.substringAfter('|', "")
        return if (identifier.matches(id) && payload.isNotEmpty()) id to payload else null
    }

    fun store(id: String, bitmap: Bitmap): String? = runCatching {
        require(identifier.matches(id) && bitmap.width == size && bitmap.height == size)
        val out = ByteArrayOutputStream()
        require(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        val data = out.toByteArray()
        require(data.size in 24..20_000)
        prefix + id + "|" + Base64.encodeToString(data, Base64.NO_WRAP)
    }.getOrNull()

    suspend fun search(query: String, start: Int): List<String>? = withContext(io) {
        val term = query.trim().take(56)
        if (term.length < 2) return@withContext emptyList()
        val url = host.newBuilder().addPathSegment("search")
            .addQueryParameter("query", term)
            .addQueryParameter("limit", "32")
            .addQueryParameter("start", start.coerceIn(0, 128).toString())
            .build()
        runCatching {
            val bytes = get(url, "application", "json", 128 * 1024) ?: return@runCatching null
            val array = JSONObject(bytes.toString(Charsets.UTF_8)).getJSONArray("icons")
            (0 until minOf(32, array.length())).mapNotNull { i ->
                array.optString(i).takeIf(identifier::matches)
            }.distinct()
        }.getOrNull()
    }

    suspend fun load(id: String): Bitmap? = withContext(io) {
        if (!identifier.matches(id)) return@withContext null
        previews.get(id)?.let { return@withContext it }
        val url = host.newBuilder().addPathSegment(id.substringBefore(':'))
            .addPathSegment(id.substringAfter(':') + ".svg").build()
        runCatching {
            val bytes = get(url, "image", "svg+xml", 24 * 1024) ?: return@runCatching null
            rasterize(bytes).also { previews.put(id, it) }
        }.getOrNull()
    }

    private fun get(url: HttpUrl, type: String, subtype: String, limit: Int): ByteArray? {
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body ?: return@use null
            val mime = body.contentType()
            if (!response.isSuccessful || mime?.type != type || mime.subtype != subtype ||
                body.contentLength() > limit.toLong()
            ) return@use null
            val src = body.source()
            if (src.request(limit.toLong() + 1)) return@use null
            src.readByteArray()
        }
    }

    // Interpret a bounded, passive subset locally; no WebView, scripts, stylesheet, links or external XML.
    internal fun rasterize(bytes: ByteArray): Bitmap {
        require(bytes.size in 1..(24 * 1024))
        val raw = bytes.toString(Charsets.UTF_8)
        require(!raw.contains("<!") && !raw.contains('&') && !raw.contains('\u0000'))
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var count = 0
        var painted = false
        var root = false
        val styles = ArrayDeque<Style>()
        styles.add(Style())
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.TEXT) require(parser.isWhitespace)
            if (parser.eventType == XmlPullParser.END_TAG) {
                canvas.restore()
                styles.removeLast()
            }
            if (parser.eventType != XmlPullParser.START_TAG) continue
            require(++count <= 96 && parser.depth <= 8)
            require(parser.namespace.isNullOrEmpty() || parser.namespace == "http://www.w3.org/2000/svg")
            val attrs = buildMap {
                for (i in 0 until parser.attributeCount) {
                    require(parser.getAttributeNamespace(i).isNullOrEmpty())
                    val key = parser.getAttributeName(i)
                    val value = parser.getAttributeValue(i)
                    require(value.length <= 12_000)
                    put(key, value)
                }
            }
            require(attrs.keys.all { it in allowed })
            canvas.save()
            val style = styles.last().read(attrs)
            styles.add(style)
            fun n(key: String, default: Float = 0f) = attrs[key]?.let(::number) ?: default
            if (parser.depth == 1) {
                require(!root && parser.name == "svg")
                val view = numbers(attrs["viewBox"] ?: error("Missing viewBox"))
                require(view.size == 4 && view[2] in 1f..1024f && view[3] in 1f..1024f)
                val scale = minOf((size - 4) / view[2], (size - 4) / view[3])
                canvas.translate((size - view[2] * scale) / 2, (size - view[3] * scale) / 2)
                canvas.scale(scale, scale)
                canvas.translate(-view[0], -view[1])
                root = true
                continue
            }
            require(root)
            val shape = when (parser.name) {
                "g" -> continue
                "path" -> {
                    val d = attrs["d"] ?: error("Missing path")
                    require(d.length <= 12_000 && pathGrammar.matches(d) && numericTokens.findAll(d).count() <= 1500)
                    require(numericTokens.findAll(d).all { number(it.value).isFinite() })
                    PathParser.createPathFromPathData(d) ?: error("Invalid path")
                }
                "circle" -> Path().apply { addCircle(n("cx"), n("cy"), n("r").coerceAtLeast(0f), Path.Direction.CW) }
                "ellipse" -> Path().apply {
                    val x = n("cx"); val y = n("cy"); val rx = n("rx").coerceAtLeast(0f); val ry = n("ry").coerceAtLeast(0f)
                    addOval(x - rx, y - ry, x + rx, y + ry, Path.Direction.CW)
                }
                "rect" -> Path().apply {
                    val x = n("x"); val y = n("y"); val w = n("width").coerceAtLeast(0f); val h = n("height").coerceAtLeast(0f)
                    val rx = n("rx", n("ry")).coerceIn(0f, w / 2)
                    val ry = n("ry", rx).coerceIn(0f, h / 2)
                    addRoundRect(x, y, x + w, y + h, rx, ry, Path.Direction.CW)
                }
                "line" -> Path().apply { moveTo(n("x1"), n("y1")); lineTo(n("x2"), n("y2")) }
                "polyline", "polygon" -> {
                    val points = numbers(attrs["points"] ?: error("Missing points"))
                    require(points.size in 4..512 && points.size % 2 == 0)
                    Path().apply {
                        moveTo(points[0], points[1])
                        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
                        if (parser.name == "polygon") close()
                    }
                }
                else -> error("Unsupported icon element")
            }
            shape.fillType = if (style.evenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
            if (style.fill > 0) canvas.drawPath(shape, style.paint(style.fill, Paint.Style.FILL))
            if (style.stroke > 0) canvas.drawPath(shape, style.paint(style.stroke, Paint.Style.STROKE))
            painted = painted || !shape.isEmpty
        }
        require(root && painted)
        return bitmap
    }

    private val allowed = setOf("viewBox", "width", "height", "fill", "stroke", "fill-rule", "clip-rule", "d",
        "stroke-width", "stroke-linecap", "stroke-linejoin", "opacity", "fill-opacity", "stroke-opacity",
        "cx", "cy", "r", "rx", "ry", "x", "y", "x1", "x2", "y1", "y2", "points")
    private val pathGrammar = Regex("[MmLlHhVvCcSsQqTtAaZzEe0-9.,+\\- \\t\\r\\n]+")
    private val numericTokens = Regex("[-+]?(?:[0-9]+\\.?[0-9]*|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?")
    private fun number(value: String): Float = value.toFloat().also { require(it.isFinite() && it in -8192f..8192f) }
    private fun numbers(value: String): List<Float> = value.trim().split(Regex("[,\\s]+")).map(::number)

    private data class Style(
        val fill: Int = 255, val stroke: Int = 0, val width: Float = 1f,
        val cap: Paint.Cap = Paint.Cap.BUTT, val join: Paint.Join = Paint.Join.MITER,
        val evenOdd: Boolean = false, val opacity: Float = 1f
    ) {
        fun paint(alpha: Int, type: Paint.Style) = Paint(Paint.ANTI_ALIAS_FLAG).also {
            it.color = Color.WHITE
            it.alpha = (alpha * opacity).toInt().coerceIn(0, 255)
            it.style = type
            it.strokeWidth = width
            it.strokeCap = cap
            it.strokeJoin = join
        }
        fun read(a: Map<String, String>): Style {
            fun color(value: String): Int = when {
                value == "none" || value == "transparent" -> 0
                value == "currentColor" || value.matches(Regex("#[0-9a-fA-F]{3,8}|[a-zA-Z]{1,20}")) -> 255
                else -> error("Unsupported paint")
            }
            fun alpha(value: Int, attr: String): Int =
                (value * (a[attr]?.let(::number)?.coerceIn(0f, 1f) ?: 1f)).toInt()
            return copy(
                fill = alpha(a["fill"]?.let(::color) ?: fill, "fill-opacity"),
                stroke = alpha(a["stroke"]?.let(::color) ?: stroke, "stroke-opacity"),
                width = a["stroke-width"]?.let(::number)?.coerceIn(0f, 64f) ?: width,
                opacity = opacity * (a["opacity"]?.let(::number)?.coerceIn(0f, 1f) ?: 1f),
                cap = when (a["stroke-linecap"]) { "round" -> Paint.Cap.ROUND; "square" -> Paint.Cap.SQUARE; "butt" -> Paint.Cap.BUTT; else -> cap },
                join = when (a["stroke-linejoin"]) { "round" -> Paint.Join.ROUND; "bevel" -> Paint.Join.BEVEL; "miter" -> Paint.Join.MITER; else -> join },
                evenOdd = a["fill-rule"]?.let { it == "evenodd" } ?: evenOdd
            )
        }
    }
}
