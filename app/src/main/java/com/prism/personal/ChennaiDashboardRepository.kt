package com.prism.personal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class ReservoirSnapshot(val name: String, val storageMcft: Double?, val capacityMcft: Double?, val fullnessPct: Double?)
data class CatchmentRainfallSnapshot(val name: String, val status: String?, val anomalyPct: Double?)

data class ChennaiDashboardSnapshot(
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val humidityPct: Int? = null,
    val rainNowMm: Double? = null,
    val windKmh: Double? = null,
    val weatherTime: String? = null,
    val modelAqi: Int? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val airTime: String? = null,
    val reservoirStorageMcft: Double? = null,
    val reservoirCapacityMcft: Double? = null,
    val reservoirFullnessPct: Double? = null,
    val waterDaysWorstCase: Double? = null,
    val rain30DaysMm: Double? = null,
    val catchmentRainfall: List<CatchmentRainfallSnapshot> = emptyList(),
    val catchmentRainfallDate: String? = null,
    val reservoirs: List<ReservoirSnapshot> = emptyList(),
    val reservoirDataDate: String? = null,
    val checkedAt: Long = 0L,
    val sourceErrors: List<String> = emptyList()
)

internal object ChennaiDashboardRepository {
    private const val PREFS = "echo_chennai_dashboard_v126"
    private const val CACHE_KEY = "last_successful_snapshot"

    private data class WeatherValues(val temperature: Double?, val feelsLike: Double?, val humidity: Int?, val rain: Double?, val wind: Double?, val time: String?)
    private data class AirValues(val aqi: Int?, val pm25: Double?, val pm10: Double?, val time: String?)
    private data class WaterValues(
        val storage: Double?, val capacity: Double?, val fullnessPct: Double?, val daysWorstCase: Double?,
        val rain30Days: Double?, val catchmentRainfall: List<CatchmentRainfallSnapshot>,
        val catchmentRainfallDate: String?, val reservoirs: List<ReservoirSnapshot>, val dataDate: String?
    )

    suspend fun refresh(context: Context): ChennaiDashboardSnapshot = withContext(Dispatchers.IO) {
        val old = readCache(context)
        coroutineScope {
            val weatherTask = async { runCatching { fetchWeather() }.getOrNull() }
            val airTask = async { runCatching { fetchAirQuality() }.getOrNull() }
            val waterTask = async { runCatching { fetchWater() }.getOrNull() }
            val weather = weatherTask.await()
            val air = airTask.await()
            val water = waterTask.await()

            val snapshot = ChennaiDashboardSnapshot(
                temperatureC = weather?.temperature ?: old?.temperatureC,
                feelsLikeC = weather?.feelsLike ?: old?.feelsLikeC,
                humidityPct = weather?.humidity ?: old?.humidityPct,
                rainNowMm = weather?.rain ?: old?.rainNowMm,
                windKmh = weather?.wind ?: old?.windKmh,
                weatherTime = weather?.time ?: old?.weatherTime,
                modelAqi = air?.aqi ?: old?.modelAqi,
                pm25 = air?.pm25 ?: old?.pm25,
                pm10 = air?.pm10 ?: old?.pm10,
                airTime = air?.time ?: old?.airTime,
                reservoirStorageMcft = water?.storage ?: old?.reservoirStorageMcft,
                reservoirCapacityMcft = water?.capacity ?: old?.reservoirCapacityMcft,
                reservoirFullnessPct = water?.fullnessPct ?: old?.reservoirFullnessPct,
                waterDaysWorstCase = water?.daysWorstCase ?: old?.waterDaysWorstCase,
                rain30DaysMm = water?.rain30Days ?: old?.rain30DaysMm,
                catchmentRainfall = water?.catchmentRainfall?.takeIf { it.any { row -> row.anomalyPct != null || row.status != null } } ?: old?.catchmentRainfall.orEmpty(),
                catchmentRainfallDate = water?.catchmentRainfallDate ?: old?.catchmentRainfallDate,
                reservoirs = water?.reservoirs?.takeIf { list -> list.any { it.storageMcft != null } } ?: old?.reservoirs.orEmpty(),
                reservoirDataDate = water?.dataDate ?: old?.reservoirDataDate,
                checkedAt = System.currentTimeMillis(),
                sourceErrors = buildList {
                    if (weather == null) add("Weather source unavailable; last saved value retained where available.")
                    if (air == null) add("Modelled air-quality source unavailable; last saved value retained where available.")
                    if (water == null) add("Neer Vazhvu water source unavailable; last saved value retained where available.")
                }
            )
            saveCache(context, snapshot)
            snapshot
        }
    }

    fun readCache(context: Context): ChennaiDashboardSnapshot? = runCatching {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CACHE_KEY, null) ?: return null
        val json = JSONObject(text)
        val array = json.optJSONArray("reservoirs") ?: JSONArray()
        val reservoirs = (0 until array.length()).mapNotNull { i ->
            val row = array.optJSONObject(i) ?: return@mapNotNull null
            ReservoirSnapshot(row.optString("name"), row.numberOrNull("storage"), row.numberOrNull("capacity"), row.numberOrNull("pct"))
        }
        ChennaiDashboardSnapshot(
            temperatureC=json.numberOrNull("temperatureC"), feelsLikeC=json.numberOrNull("feelsLikeC"),
            humidityPct=json.intOrNull("humidityPct"), rainNowMm=json.numberOrNull("rainNowMm"), windKmh=json.numberOrNull("windKmh"),
            weatherTime=json.stringOrNull("weatherTime"), modelAqi=json.intOrNull("modelAqi"), pm25=json.numberOrNull("pm25"),
            pm10=json.numberOrNull("pm10"), airTime=json.stringOrNull("airTime"),
            reservoirStorageMcft=json.numberOrNull("reservoirStorageMcft"), reservoirCapacityMcft=json.numberOrNull("reservoirCapacityMcft"),
            reservoirFullnessPct=json.numberOrNull("reservoirFullnessPct"), waterDaysWorstCase=json.numberOrNull("waterDaysWorstCase"),
            rain30DaysMm=json.numberOrNull("rain30DaysMm"),
            catchmentRainfall=run {
                val rows=json.optJSONArray("catchmentRainfall") ?: JSONArray()
                (0 until rows.length()).mapNotNull { i -> rows.optJSONObject(i)?.let { CatchmentRainfallSnapshot(it.optString("name"),it.stringOrNull("status"),it.numberOrNull("anomalyPct")) } }
            },
            catchmentRainfallDate=json.stringOrNull("catchmentRainfallDate"),
            reservoirs=reservoirs, reservoirDataDate=json.stringOrNull("reservoirDataDate"),
            checkedAt=json.optLong("checkedAt"), sourceErrors=buildList {
                val errors=json.optJSONArray("sourceErrors") ?: JSONArray()
                for(i in 0 until errors.length()) add(errors.optString(i))
            }
        )
    }.getOrNull()

    private fun saveCache(context: Context, value: ChennaiDashboardSnapshot) {
        val json=JSONObject().apply {
            put("temperatureC",value.temperatureC.jsonValue()); put("feelsLikeC",value.feelsLikeC.jsonValue())
            put("humidityPct",value.humidityPct.jsonValue()); put("rainNowMm",value.rainNowMm.jsonValue())
            put("windKmh",value.windKmh.jsonValue()); put("weatherTime",value.weatherTime.jsonValue())
            put("modelAqi",value.modelAqi.jsonValue()); put("pm25",value.pm25.jsonValue()); put("pm10",value.pm10.jsonValue())
            put("airTime",value.airTime.jsonValue()); put("reservoirStorageMcft",value.reservoirStorageMcft.jsonValue())
            put("reservoirCapacityMcft",value.reservoirCapacityMcft.jsonValue()); put("reservoirFullnessPct",value.reservoirFullnessPct.jsonValue())
            put("waterDaysWorstCase",value.waterDaysWorstCase.jsonValue()); put("rain30DaysMm",value.rain30DaysMm.jsonValue())
            put("reservoirDataDate",value.reservoirDataDate.jsonValue()); put("catchmentRainfallDate",value.catchmentRainfallDate.jsonValue()); put("checkedAt",value.checkedAt)
            put("catchmentRainfall",JSONArray().apply { value.catchmentRainfall.forEach { row -> put(JSONObject().apply {
                put("name",row.name); put("status",row.status.jsonValue()); put("anomalyPct",row.anomalyPct.jsonValue())
            }) } })
            put("sourceErrors",JSONArray(value.sourceErrors))
            put("reservoirs",JSONArray().apply {
                value.reservoirs.forEach { r -> put(JSONObject().apply {
                    put("name",r.name); put("storage",r.storageMcft.jsonValue()); put("capacity",r.capacityMcft.jsonValue()); put("pct",r.fullnessPct.jsonValue())
                }) }
            })
        }
        context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(CACHE_KEY,json.toString()).apply()
    }

    private fun fetchWeather(): WeatherValues {
        val url="https://api.open-meteo.com/v1/forecast?latitude=13.0827&longitude=80.2707&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,wind_speed_10m&timezone=Asia%2FKolkata"
        val current=JSONObject(httpGet(url)).optJSONObject("current") ?: error("Weather response missing current values")
        return WeatherValues(current.numberOrNull("temperature_2m"),current.numberOrNull("apparent_temperature"),
            current.intOrNull("relative_humidity_2m"),current.numberOrNull("precipitation"),current.numberOrNull("wind_speed_10m"),current.stringOrNull("time"))
    }

    private fun fetchAirQuality(): AirValues {
        val url="https://air-quality-api.open-meteo.com/v1/air-quality?latitude=13.0827&longitude=80.2707&current=us_aqi,pm2_5,pm10&timezone=Asia%2FKolkata"
        val current=JSONObject(httpGet(url)).optJSONObject("current") ?: error("Air-quality response missing current values")
        return AirValues(current.intOrNull("us_aqi"),current.numberOrNull("pm2_5"),current.numberOrNull("pm10"),current.stringOrNull("time"))
    }

    private suspend fun fetchWater(): WaterValues = coroutineScope {
        val factsTask=async { runCatching { JSONObject(httpGet("https://www.neervazhvu.org/api/facts")) }.getOrNull() }
        val pageTask=async { runCatching { httpGet("https://www.neervazhvu.org/chennai") }.getOrNull() }
        val facts=factsTask.await()
        val pageText=pageTask.await().orEmpty()
            .replace(Regex("(?is)<[^>]+>")," ").replace("&nbsp;"," ",ignoreCase=true)
            .replace("&amp;","&",ignoreCase=true).replace("&#39;","'",ignoreCase=true)
            .replace("&quot;","\"",ignoreCase=true).replace(Regex("\\s+")," ").trim()

        fun fact(id:String):JSONObject? {
            val rows=facts?.optJSONArray("facts") ?: return null
            return (0 until rows.length()).asSequence().mapNotNull { rows.optJSONObject(it) }.firstOrNull { it.optString("id")==id }
        }
        val reservoirFact=fact("reservoir-today")
        // Catchment rainfall is published in the rendered Chennai dashboard, not reliably in the facts API.

        val storage=reservoirFact?.optString("value")?.toCleanNumber()
        val unit=reservoirFact?.optString("unit").orEmpty()
        val fullness=Regex("(?i)\\(?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*%").find(unit)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val capacity=Regex("(?i)of\\s+([0-9,]+(?:\\.[0-9]+)?)\\s*MCFT").find(unit)?.groupValues?.getOrNull(1)?.toCleanNumber()
        val rainfall:Double? = null
        val rainfallNames=listOf("Chembarambakkam","Red Hills (Puzhal)","Poondi","Cholavaram")
        val rainfallRows=rainfallNames.map { name ->
            val at=pageText.indexOf(name, pageText.indexOf("Catchment Rainfall Context", ignoreCase=true).coerceAtLeast(0), ignoreCase=true)
            val snippet=if(at<0) "" else pageText.substring(at+name.length,minOf(pageText.length,at+name.length+100))
            val match=Regex("(?i)(well below|below|near normal|above|well above)\\s*-?\\s*([0-9]+(?:\\.[0-9]+)?)?\\s*%?").find(snippet)
            CatchmentRainfallSnapshot(name,match?.groupValues?.getOrNull(1)?.replace(Regex("\\s+")," ")?.lowercase(),match?.groupValues?.getOrNull(2)?.toDoubleOrNull())
        }
        val rainfallDate=Regex("(?i)Catchment rainfall through\\s+([^.(]+)\\s*\\(30-day window\\)").find(pageText)?.groupValues?.getOrNull(1)?.trim()
        val dataDate=reservoirFact?.optString("data_date")?.takeIf { it.isNotBlank() && it!="null" }
            ?: Regex("(?i)(?:Reading of|Updated)\\s+([0-9]{1,2}\\s+[A-Za-z]{3,}\\s+[0-9]{4})").find(pageText)?.groupValues?.getOrNull(1)
        val days=Regex("(?i)Worst\\s+case\\s*\\(no\\s+rain\\)\\s*:?\\s*([0-9,]+(?:\\.[0-9]+)?)\\s*days?")
            .find(pageText)?.groupValues?.getOrNull(1)?.toCleanNumber()
            ?: Regex("(?i)No\\s+rain\\s+scenario\\s*:?\\s*([0-9,]+(?:\\.[0-9]+)?)\\s*days?").find(pageText)?.groupValues?.getOrNull(1)?.toCleanNumber()

        val reservoirNames=listOf("Chembarambakkam","Red Hills (Puzhal)","Poondi","Veeranam","Kannankottai","Cholavaram")
        val section=pageText.substring(pageText.indexOf("Reservoir Status",ignoreCase=true).takeIf { it>=0 } ?: 0)
        val reservoirs=reservoirNames.map { name ->
            val at=section.indexOf(name,ignoreCase=true)
            val snippet=if(at<0) "" else section.substring(at+name.length,minOf(section.length,at+name.length+300))
            val match=Regex("(?i)([0-9]{1,3}(?:\\.[0-9]+)?)\\s*%\\s*([0-9,]+)\\s*mcft\\s+of\\s+([0-9,]+)\\s*mcft\\s+capacity").find(snippet)
            ReservoirSnapshot(name,match?.groupValues?.getOrNull(2)?.toCleanNumber(),match?.groupValues?.getOrNull(3)?.toCleanNumber(),match?.groupValues?.getOrNull(1)?.toDoubleOrNull())
        }
        val parsedStorage=reservoirs.mapNotNull { it.storageMcft }.takeIf { it.isNotEmpty() }?.sum()
        val parsedCapacity=reservoirs.mapNotNull { it.capacityMcft }.takeIf { it.isNotEmpty() }?.sum()
        val totalStorage=storage ?: parsedStorage
        val totalCapacity=capacity ?: parsedCapacity
        val fullnessPct=fullness ?: if(totalStorage!=null && totalCapacity!=null && totalCapacity>0) totalStorage*100.0/totalCapacity else null
        if(totalStorage==null && days==null && rainfall==null && reservoirs.none { it.storageMcft!=null } && rainfallRows.none { it.status!=null || it.anomalyPct!=null }) error("No readable Chennai water data returned")
        WaterValues(totalStorage,totalCapacity,fullnessPct,days,rainfall,rainfallRows,rainfallDate,reservoirs,dataDate)
    }

    private fun httpGet(address:String):String {
        val c=(URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout=7000; readTimeout=9000; requestMethod="GET"; instanceFollowRedirects=true
            setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36 ECHO/12.6")
            setRequestProperty("Accept","application/json,text/html,application/xhtml+xml,*/*;q=0.8")
            setRequestProperty("Accept-Language","en-IN,en;q=0.9")
        }
        try {
            if(c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(2_000_000) }
        } finally { c.disconnect() }
    }

    private fun JSONObject.numberOrNull(k:String):Double? = if(!has(k)||isNull(k)) null else optDouble(k).takeIf { it.isFinite() }
    private fun JSONObject.intOrNull(k:String):Int? = if(!has(k)||isNull(k)) null else optInt(k)
    private fun JSONObject.stringOrNull(k:String):String? = if(!has(k)||isNull(k)) null else optString(k).takeIf { it.isNotBlank()&&it!="null" }
    private fun String?.toCleanNumber():Double? = this?.replace(",","")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
    private fun Double?.jsonValue():Any = this ?: JSONObject.NULL
    private fun Int?.jsonValue():Any = this ?: JSONObject.NULL
    private fun String?.jsonValue():Any = this ?: JSONObject.NULL
}
