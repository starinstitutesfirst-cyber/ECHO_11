package com.prism.personal

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private data class DashboardSources(
    val weather: JSONObject?,
    val air: JSONObject?,
    val facts: JSONObject?,
    val page: String?
)

internal data class ChennaiReservoirStatus(
    val name: String,
    val fillPct: Double,
    val storageMcft: Double,
    val capacityMcft: Double,
    val inflowCusecs: Double?,
    val outflowCusecs: Double?
)

internal data class ChennaiDashboardSnapshot(
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val humidityPct: Int? = null,
    val windKmh: Double? = null,
    val weatherLabel: String? = null,
    val weatherUpdatedAt: String? = null,
    val aqi: Int? = null,
    val pm25: Double? = null,
    val airUpdatedAt: String? = null,
    val rainfall30dMm: Double? = null,
    val reservoirStorageMcft: Double? = null,
    val reservoirCapacityMcft: Double? = null,
    val reservoirFillPct: Double? = null,
    val reservoirDate: String? = null,
    val waterDaysLeft: Int? = null,
    val worstCaseDays: Int? = null,
    val currentTrend: String? = null,
    val waterDate: String? = null,
    val reservoirs: List<ChennaiReservoirStatus> = emptyList(),
    val fetchedAt: Long = 0L
)

internal object ChennaiDashboardRepository {
    private const val PREFS = "prism_final"
    private const val CACHE_KEY = "chennai_dashboard_snapshot_v1"
    private const val NEER_FACTS = "https://www.neervazhvu.org/api/facts"
    private const val NEER_CHENNAI = "https://www.neervazhvu.org/chennai"
    private const val WEATHER_URL =
        "https://api.open-meteo.com/v1/forecast?latitude=13.0827&longitude=80.2707" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
            "&daily=precipitation_sum&forecast_days=1&timezone=Asia%2FKolkata"
    private const val AIR_URL =
        "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=13.0827&longitude=80.2707" +
            "&current=us_aqi,pm2_5,pm10,nitrogen_dioxide&timezone=Asia%2FKolkata"

    fun loadCached(context: Context): ChennaiDashboardSnapshot? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(CACHE_KEY, null) ?: return null
        return runCatching { fromJson(JSONObject(raw)) }.getOrNull()
    }

    suspend fun refresh(context: Context): ChennaiDashboardSnapshot = withContext(Dispatchers.IO) {
        val previous = loadCached(context) ?: ChennaiDashboardSnapshot()
        val sources = coroutineScope {
            val weatherCall = async { runCatching { fetchJson(WEATHER_URL) }.getOrNull() }
            val airCall = async { runCatching { fetchJson(AIR_URL) }.getOrNull() }
            val factsCall = async { runCatching { fetchJson(NEER_FACTS) }.getOrNull() }
            val pageCall = async { runCatching { fetchText(NEER_CHENNAI) }.getOrNull() }
            DashboardSources(
                weather = weatherCall.await(),
                air = airCall.await(),
                facts = factsCall.await(),
                page = pageCall.await()
            )
        }

        val weatherCurrent = sources.weather?.optJSONObject("current")
        val currentTime = weatherCurrent?.optString("time").orEmpty().takeIf { it.isNotBlank() }
        val airCurrent = sources.air?.optJSONObject("current")
        val factsArray = sources.facts?.optJSONArray("facts") ?: JSONArray()

        fun fact(id: String): JSONObject? {
            for (index in 0 until factsArray.length()) {
                val item = factsArray.optJSONObject(index) ?: continue
                if (item.optString("id") == id) return item
            }
            return null
        }

        val reservoirFact = fact("reservoir-today")
        val rainfallFact = fact("rainfall-last-30d")
        val reservoirValue = reservoirFact?.optString("value")?.replace(",", "")?.toDoubleOrNull()
        val reservoirUnit = reservoirFact?.optString("unit").orEmpty()
        val capacity = Regex("""of\\s*([0-9,.]+)\\s*MCFT""", RegexOption.IGNORE_CASE)
            .find(reservoirUnit)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
        val fillPct = Regex("""([0-9]+(?:\\.[0-9]+)?)%""")
            .find(reservoirUnit)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        val pageText = sources.page?.let(::plainText).orEmpty()
        val parsedReservoirs = parseReservoirs(pageText)
        val daysLeft = parseDays(pageText)
        val worstCase = parseWorstCase(pageText)
        val trend = parseCurrentTrend(pageText)

        val next = ChennaiDashboardSnapshot(
            temperatureC = weatherCurrent?.number("temperature_2m") ?: previous.temperatureC,
            feelsLikeC = weatherCurrent?.number("apparent_temperature") ?: previous.feelsLikeC,
            humidityPct = weatherCurrent?.number("relative_humidity_2m")?.toInt() ?: previous.humidityPct,
            windKmh = weatherCurrent?.number("wind_speed_10m") ?: previous.windKmh,
            weatherLabel = weatherCurrent?.number("weather_code")?.toInt()?.let(::weatherDescription)
                ?: previous.weatherLabel,
            weatherUpdatedAt = currentTime ?: previous.weatherUpdatedAt,
            aqi = airCurrent?.number("us_aqi")?.toInt() ?: previous.aqi,
            pm25 = airCurrent?.number("pm2_5") ?: previous.pm25,
            airUpdatedAt = airCurrent?.optString("time")?.takeIf { it.isNotBlank() }
                ?: previous.airUpdatedAt,
            rainfall30dMm = rainfallFact?.optString("value")?.replace(",", "")?.toDoubleOrNull()
                ?: previous.rainfall30dMm,
            reservoirStorageMcft = reservoirValue ?: previous.reservoirStorageMcft,
            reservoirCapacityMcft = capacity ?: previous.reservoirCapacityMcft,
            reservoirFillPct = fillPct ?: previous.reservoirFillPct,
            reservoirDate = reservoirFact?.optString("data_date")?.takeIf { it.isNotBlank() }
                ?: previous.reservoirDate,
            waterDaysLeft = daysLeft ?: previous.waterDaysLeft,
            worstCaseDays = worstCase ?: previous.worstCaseDays,
            currentTrend = trend ?: previous.currentTrend,
            waterDate = parseWaterDate(pageText) ?: previous.waterDate,
            reservoirs = parsedReservoirs.ifEmpty { previous.reservoirs },
            fetchedAt = System.currentTimeMillis()
        )

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(CACHE_KEY, toJson(next).toString())
            .apply()
        next
    }

    private fun fetchJson(address: String): JSONObject = JSONObject(fetchText(address))

    private fun fetchText(address: String): String {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 7_500
            requestMethod = "GET"
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36 ECHO/1.0"
            )
            setRequestProperty("Accept", "application/json,text/html;q=0.9,*/*;q=0.8")
            setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP ${code} from ${URL(address).host}")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val out = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    out.append(buffer, 0, read)
                    if (out.length > 2_500_000) throw java.io.IOException("Dashboard response too large")
                }
                out.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun plainText(html: String): String =
        html.replace(Regex("""(?is)<script\\b[^>]*>.*?</script>"""), " ")
            .replace(Regex("""(?is)<style\\b[^>]*>.*?</style>"""), " ")
            .replace(Regex("""(?is)<noscript\\b[^>]*>.*?</noscript>"""), " ")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace("&#8377;", "₹")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""\\s+"""), " ")
            .trim()

    private fun parseReservoirs(text: String): List<ChennaiReservoirStatus> {
        val names = listOf(
            "Chembarambakkam",
            "Red Hills(?:\\s*\\(Puzhal\\))?",
            "Poondi",
            "Veeranam",
            "Kannankottai(?:\\s*\\(TK\\))?",
            "Cholavaram"
        )
        val namePattern = names.joinToString("|")
        val regex = Regex(
            """($namePattern)\\s+([0-9]+(?:\\.[0-9]+)?)%\\s+([0-9,]+)\\s*mcft\\s+of\\s+([0-9,]+)\\s*mcft\\s+capacity\\s+In\\s*:?\\s*([0-9,]+)\\s+Out\\s*:?\\s*([0-9,]+)""",
            RegexOption.IGNORE_CASE
        )
        return regex.findAll(text).mapNotNull { match ->
            val storage = match.groupValues[3].numberOrNull() ?: return@mapNotNull null
            val capacity = match.groupValues[4].numberOrNull() ?: return@mapNotNull null
            ChennaiReservoirStatus(
                name = match.groupValues[1].replace(Regex("""\\s*\\(.*?\\)"""), "").trim(),
                fillPct = match.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null,
                storageMcft = storage,
                capacityMcft = capacity,
                inflowCusecs = match.groupValues[5].numberOrNull(),
                outflowCusecs = match.groupValues[6].numberOrNull()
            )
        }.distinctBy { it.name.lowercase(Locale.ROOT) }.toList()
    }

    private fun parseDays(text: String): Int? {
        val section = text.substringAfter("Days of Water Left", "").take(500)
        return Regex("""([0-9]{1,3})\\s*days?\\+?""", RegexOption.IGNORE_CASE)
            .find(section)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun parseWorstCase(text: String): Int? {
        val section = text.substringAfter("Worst case", "").take(160)
        return Regex("""([0-9]{1,3})\\s*days?""", RegexOption.IGNORE_CASE)
            .find(section)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun parseCurrentTrend(text: String): String? {
        val section = text.substringAfter("Current trend:", "").take(100)
        return Regex("""^\\s*([0-9]+(?:\\.[0-9]+)?\\s*(?:yr|years?|days?))""", RegexOption.IGNORE_CASE)
            .find(section)?.groupValues?.getOrNull(1)?.trim()
    }

    private fun parseWaterDate(text: String): String? {
        val section = text.substringAfter("Days of Water Left", "").take(160)
        return Regex("""Updated\\s+([0-9]{1,2}\\s+[A-Za-z]{3}\\s+[0-9]{4})""", RegexOption.IGNORE_CASE)
            .find(section)?.groupValues?.getOrNull(1)
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Current conditions"
    }

    private fun JSONObject.number(key: String): Double? {
        val value = optDouble(key, Double.NaN)
        return value.takeIf { it.isFinite() }
    }

    private fun String.numberOrNull(): Double? = replace(",", "").toDoubleOrNull()

    private fun toJson(data: ChennaiDashboardSnapshot) = JSONObject().apply {
        put("temperatureC", data.temperatureC ?: JSONObject.NULL)
        put("feelsLikeC", data.feelsLikeC ?: JSONObject.NULL)
        put("humidityPct", data.humidityPct ?: JSONObject.NULL)
        put("windKmh", data.windKmh ?: JSONObject.NULL)
        put("weatherLabel", data.weatherLabel ?: JSONObject.NULL)
        put("weatherUpdatedAt", data.weatherUpdatedAt ?: JSONObject.NULL)
        put("aqi", data.aqi ?: JSONObject.NULL)
        put("pm25", data.pm25 ?: JSONObject.NULL)
        put("airUpdatedAt", data.airUpdatedAt ?: JSONObject.NULL)
        put("rainfall30dMm", data.rainfall30dMm ?: JSONObject.NULL)
        put("reservoirStorageMcft", data.reservoirStorageMcft ?: JSONObject.NULL)
        put("reservoirCapacityMcft", data.reservoirCapacityMcft ?: JSONObject.NULL)
        put("reservoirFillPct", data.reservoirFillPct ?: JSONObject.NULL)
        put("reservoirDate", data.reservoirDate ?: JSONObject.NULL)
        put("waterDaysLeft", data.waterDaysLeft ?: JSONObject.NULL)
        put("worstCaseDays", data.worstCaseDays ?: JSONObject.NULL)
        put("currentTrend", data.currentTrend ?: JSONObject.NULL)
        put("waterDate", data.waterDate ?: JSONObject.NULL)
        put("fetchedAt", data.fetchedAt)
        put("reservoirs", JSONArray().apply {
            data.reservoirs.forEach { row ->
                put(JSONObject().apply {
                    put("name", row.name)
                    put("fillPct", row.fillPct)
                    put("storageMcft", row.storageMcft)
                    put("capacityMcft", row.capacityMcft)
                    put("inflowCusecs", row.inflowCusecs ?: JSONObject.NULL)
                    put("outflowCusecs", row.outflowCusecs ?: JSONObject.NULL)
                })
            }
        })
    }

    private fun fromJson(json: JSONObject): ChennaiDashboardSnapshot {
        fun double(key: String) = json.optDouble(key, Double.NaN).takeIf { it.isFinite() }
        fun int(key: String) = json.optInt(key).takeIf { json.has(key) && !json.isNull(key) }
        fun string(key: String) = json.optString(key).takeIf { it.isNotBlank() && it != "null" }
        val reservoirs = mutableListOf<ChennaiReservoirStatus>()
        val rows = json.optJSONArray("reservoirs") ?: JSONArray()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            reservoirs += ChennaiReservoirStatus(
                row.optString("name"),
                row.optDouble("fillPct"),
                row.optDouble("storageMcft"),
                row.optDouble("capacityMcft"),
                row.optDouble("inflowCusecs", Double.NaN).takeIf { it.isFinite() },
                row.optDouble("outflowCusecs", Double.NaN).takeIf { it.isFinite() }
            )
        }
        return ChennaiDashboardSnapshot(
            temperatureC = double("temperatureC"),
            feelsLikeC = double("feelsLikeC"),
            humidityPct = int("humidityPct"),
            windKmh = double("windKmh"),
            weatherLabel = string("weatherLabel"),
            weatherUpdatedAt = string("weatherUpdatedAt"),
            aqi = int("aqi"),
            pm25 = double("pm25"),
            airUpdatedAt = string("airUpdatedAt"),
            rainfall30dMm = double("rainfall30dMm"),
            reservoirStorageMcft = double("reservoirStorageMcft"),
            reservoirCapacityMcft = double("reservoirCapacityMcft"),
            reservoirFillPct = double("reservoirFillPct"),
            reservoirDate = string("reservoirDate"),
            waterDaysLeft = int("waterDaysLeft"),
            worstCaseDays = int("worstCaseDays"),
            currentTrend = string("currentTrend"),
            waterDate = string("waterDate"),
            reservoirs = reservoirs,
            fetchedAt = json.optLong("fetchedAt")
        )
    }
}
