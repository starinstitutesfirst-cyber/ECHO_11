package com.prism.personal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.random.Random
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class WelcomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (NewsNotifications.isEnabled(this) && NewsNotifications.canPost(this)) NewsNotifications.schedule(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(
                primary=Color(0xFFB9D2FF), onPrimary=Color(0xFF09111C),
                background=Color(0xFF09111C), surface=Color(0xFF142033), onSurface=Color(0xFFF4F7FC)
            )) {
                ChennaiHomeScreen(onEnter={
                    startActivity(Intent(this,MainActivity::class.java))
                })
            }
        }
    }
}

@Composable
private fun ChennaiHomeScreen(onEnter:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(ChennaiDashboardRepository.readCache(context)) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshMessage by remember { mutableStateOf("") }
    var headlineStories by remember { mutableStateOf(emptyList<NewsStory>()) }
    var newsLoading by remember { mutableStateOf(true) }
    var newsStatus by remember { mutableStateOf("Warming up your topic briefings…") }
    val heroBackdropKey = remember { "chennai-welcome-${System.currentTimeMillis()}-${Random.nextInt()}" }
    val refreshDashboard:()->Unit = {
        if(!refreshing) scope.launch {
            refreshing=true
            refreshMessage=""
            try {
                snapshot=withContext(Dispatchers.IO) { ChennaiDashboardRepository.refresh(context) }
                refreshMessage="Dashboard checked just now"
            } catch (_:Exception) {
                refreshMessage="Couldn't refresh every source. Saved figures remain available."
            } finally { refreshing=false }
        }
    }
    LaunchedEffect(Unit) {
        // All welcome-page refreshes are best-effort. Navigation never waits for feeds.
        refreshDashboard()
        headlineStories = NewsRepository.loadCache(context)
            .sortedByDescending { it.publishedAt ?: 0L }.take(4)
        newsLoading = false
        newsStatus = if (headlineStories.isEmpty()) "Your briefing will load inside ECHO."
            else "${headlineStories.size} saved headlines ready"
        scope.launch {
            val refreshed = withTimeoutOrNull(20_000L) {
                withContext(Dispatchers.IO) {
                    if (NewsRepository.hasRecentRefresh(context)) NewsRepository.loadCache(context)
                    else NewsRepository.refresh(context, NewsRepository.loadTopics(context), resolveImages = false)
                }
            }
            if (refreshed != null) {
                headlineStories = refreshed.sortedByDescending { it.publishedAt ?: 0L }.take(4)
                val counts = refreshed.groupingBy { it.category }.eachCount()
                val readyTopics = counts.count { it.value >= 30 }
                newsStatus = "${refreshed.size} recent stories · $readyTopics topics with 30+"
            } else {
                newsStatus = "Some feeds are taking longer. Open ECHO to read available stories."
            }
        }
    }

    val data=snapshot
    val storage=data?.reservoirStorageMcft?.let(::formatCompact) ?: "—"
    val capacity=data?.reservoirCapacityMcft?.let(::formatCompact) ?: "—"
    val fullness=data?.reservoirFullnessPct?.let { String.format(Locale.US,"%.1f%%",it) } ?: "—"
    val temperature=data?.temperatureC?.let { "${it.toInt()}°" } ?: "—"
    val aqi=data?.modelAqi?.toString() ?: "—"

    Column(
        Modifier.fillMaxSize().background(Color(0xFF09111C)).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal=17.dp,vertical=12.dp),
        verticalArrangement=Arrangement.spacedBy(13.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(430.dp).clip(RoundedCornerShape(30.dp))) {
            EchoFallbackImage(heroBackdropKey, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color(0x18071118), Color(0x36071118), Color(0xD8071118))
                )
            ))
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("ECHO", color=Color.White, fontSize=29.sp, fontWeight=FontWeight.Black, letterSpacing=3.5.sp)
                        Text("URBAN INTELLIGENCE", color=Color(0xFFDCE8F7), fontSize=9.sp, letterSpacing=2.sp, fontWeight=FontWeight.Bold)
                    }
                    Surface(color=Color(0xB817283B),shape=RoundedCornerShape(30.dp)) {
                        Row(Modifier.padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(Color(0xFF8FE0B2)))
                            Spacer(Modifier.width(7.dp))
                            Text("CHENNAI BRIEFING",color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=0.6.sp)
                        }
                    }
                }
                Surface(
                    onClick = onEnter,
                    color = Color(0xFFB9D2FF),
                    contentColor = Color(0xFF09111C),
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                        Text("ENTER ECHO",fontWeight=FontWeight.ExtraBold,fontSize=12.sp,letterSpacing=1.sp)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Filled.ArrowForward,null,modifier=Modifier.size(17.dp))
                    }
                }
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text(currentDateLabel().uppercase(Locale.ENGLISH),color=Color(0xFFD6E4F8),fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.7.sp)
                    Text(chennaiGreeting(),color=Color(0xFFE2EDFF),fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                    Text(
                        "A city never\nstands still.",
                        color=Color.White,fontSize=42.sp,lineHeight=46.sp,fontWeight=FontWeight.ExtraBold,
                        letterSpacing=(-1.2).sp
                    )
                    Text(
                        "Track the pulse of Chennai — its water, weather, air and the stories shaping tomorrow.",
                        color=Color(0xFFE0E9F5),fontSize=13.sp,lineHeight=19.sp
                    )
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(temperature,color=Color.White,fontSize=34.sp,fontWeight=FontWeight.ExtraBold)
                            Text("CHENNAI · CURRENT TEMPERATURE",color=Color(0xFFD1DDF0),fontSize=8.sp,fontWeight=FontWeight.Bold,letterSpacing=0.7.sp)
                        }
                        Surface(
                            color=Color(0xFFB9D2FF),shape=RoundedCornerShape(15.dp),
                            modifier=Modifier.height(48.dp).widthIn(min=145.dp).clickable { onEnter() }
                        ) {
                            Row(Modifier.padding(horizontal=15.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text("EXPLORE ECHO",color=Color(0xFF09111C),fontSize=11.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=0.6.sp)
                                Spacer(Modifier.width(7.dp))
                                Icon(Icons.Filled.ArrowForward,null,tint=Color(0xFF09111C),modifier=Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Color.Transparent)
                .then(Modifier)) {
                androidx.compose.foundation.layout.Box(
                    Modifier.align(Alignment.BottomEnd).padding(1.dp)
                        .width(1.dp).height(1.dp)
                )
            }
        }
        Text(
            "YOUR DAILY CITY BRIEFING",
            color=Color(0xFFB9D2FF),fontWeight=FontWeight.Bold,fontSize=10.sp,letterSpacing=1.6.sp
        )
        Text("THE CITY AT A GLANCE",color=Color(0xFFB9D2FF),fontWeight=FontWeight.Bold,fontSize=10.sp,letterSpacing=1.4.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"MODELLED AQI",aqi,
                data?.pm25?.let { "PM2.5 ${formatOne(it)} µg/m³" } ?: "PM2.5 unavailable",Icons.Filled.Air)
            CityMetricCard(Modifier.weight(1f),"RESERVOIR STORAGE",storage,
                if(data?.reservoirFullnessPct!=null) "$fullness of $capacity MCFT" else "Unavailable",Icons.Filled.WaterDrop)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"WATER RUNWAY",
                data?.waterDaysWorstCase?.let { "${formatCompact(it)} days" } ?: "—",
                if(data?.waterDaysWorstCase!=null) "Worst-case · no-rain scenario" else "Unavailable",Icons.Filled.Cloud)
            CityMetricCard(Modifier.weight(1f),"RAINFALL · 30 DAYS",
                data?.rain30DaysMm?.let { "${formatOne(it)} mm" } ?: "—",
                "Neer Vazhvu published data",Icons.Filled.WbSunny)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"HUMIDITY",data?.humidityPct?.let { "$it%" } ?: "—","Relative humidity · current model",Icons.Filled.Cloud)
            CityMetricCard(Modifier.weight(1f),"WIND SPEED",data?.windKmh?.let { "${formatOne(it)} km/h" } ?: "—",data?.rainNowMm?.let { "Rain now · ${formatOne(it)} mm" } ?: "Current precipitation",Icons.Filled.Air)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"PM10",data?.pm10?.let { formatOne(it) } ?: "—","µg/m³ · modelled concentration",Icons.Filled.Air)
            CityMetricCard(Modifier.weight(1f),"PM2.5",data?.pm25?.let { formatOne(it) } ?: "—","µg/m³ · modelled concentration",Icons.Filled.Air)
        }
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(21.dp)) {
            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                val reservoirDateLabel = data?.reservoirDataDate ?: "date unavailable"
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("CHENNAI RESERVOIRS",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold,letterSpacing=0.9.sp)
                        Text("CMWSSB storage · $reservoirDateLabel",color=Color(0xFF91A6C1),fontSize=10.sp)
                    }
                    Text(fullness,color=Color(0xFFB9D2FF),fontSize=18.sp,fontWeight=FontWeight.Bold)
                }
                val reservoirs=data?.reservoirs.orEmpty()
                listOf("Chembarambakkam","Red Hills (Puzhal)","Poondi","Veeranam","Kannankottai","Cholavaram").forEach { name ->
                    val reservoir=reservoirs.firstOrNull { it.name.equals(name,true) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(name,color=Color(0xFFE5ECF7),fontSize=12.sp,modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(reservoir?.let {
                            val amount=it.storageMcft?.let(::formatCompact) ?: "—"
                            val pct=it.fullnessPct?.let { value -> String.format(Locale.US,"%.1f%%",value) } ?: "—"
                            "$amount MCFT · $pct"
                        } ?: "—",color=if(reservoir?.storageMcft==null) Color(0xFF8092AA) else Color.White,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(19.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("LATEST HEADLINES",color=Color(0xFFB9D2FF),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                        Text("News is loading in the background while you read the city briefing.",color=Color(0xFF91A6C1),fontSize=10.sp)
                    }
                    if(newsLoading) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp,color=Color(0xFFB9D2FF))
                    else Text("${headlineStories.size} ready",color=Color(0xFFB9D2FF),fontSize=10.sp,fontWeight=FontWeight.Bold)
                }
                headlineStories.forEachIndexed { index, story ->
                    if(index>0) HorizontalDivider(color=Color(0xFF2A3B52))
                    Text(story.title,color=Color(0xFFE8EFF9),fontSize=12.sp,fontWeight=FontWeight.SemiBold,lineHeight=17.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text("${story.publisher} · ${story.category}",color=Color(0xFF91A6C1),fontSize=9.sp)
                }
                Text(newsStatus,color=Color(0xFFB9D2FF),fontSize=9.sp,lineHeight=13.sp)
            }
        }
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF102638)),shape=RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Filled.WaterDrop,null,tint=Color(0xFF8ED8E8),modifier=Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("NEER VAZHVU · WATER RUNWAY",color=Color(0xFFBDECF4),fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                }
                Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(data?.waterDaysWorstCase?.let { formatCompact(it) } ?: "—",color=Color.White,fontSize=36.sp,fontWeight=FontWeight.ExtraBold)
                    Text("days of supply · no-rain scenario",color=Color(0xFFB7CAD8),fontSize=11.sp,modifier=Modifier.padding(bottom=7.dp))
                }
                Text("Published water-runway estimate from Neer Vazhvu. It is a scenario indicator, not a guarantee of supply duration.",color=Color(0xFF9FB8C9),fontSize=10.sp,lineHeight=15.sp)
                Text("Reservoir reading: ${data?.reservoirDataDate ?: "date unavailable"}",color=Color(0xFFD7E7F2),fontSize=10.sp)
            }
        }
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("CHENNAI CATCHMENT RAINFALL",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold,letterSpacing=0.8.sp)
                        Text("30-day rainfall anomaly against seasonal normal",color=Color(0xFF91A6C1),fontSize=10.sp)
                    }
                    Text(data?.catchmentRainfallDate ?: "—",color=Color(0xFFB9D2FF),fontSize=9.sp)
                }
                val rainRows=data?.catchmentRainfall.orEmpty()
                if(rainRows.isEmpty()) {
                    Text("Unavailable",color=Color(0xFFFFC58E),fontSize=17.sp,fontWeight=FontWeight.Bold)
                    Text("Neer Vazhvu catchment rainfall reading could not be parsed. Refresh to retry.",color=Color(0xFF91A6C1),fontSize=10.sp,lineHeight=14.sp)
                } else {
                    rainRows.forEach { rain ->
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text(rain.name,color=Color(0xFFE5ECF7),fontSize=11.sp,modifier=Modifier.weight(1f))
                            Text(
                                listOfNotNull(rain.status?.replaceFirstChar { it.uppercase() },rain.anomalyPct?.let { "${formatOne(kotlin.math.abs(it))}%" }).joinToString(" · ").ifBlank { "Unavailable" },
                                color=when {
                                    rain.status?.contains("below",true)==true -> Color(0xFFFFC58E)
                                    rain.status?.contains("above",true)==true -> Color(0xFF8FE0B2)
                                    else -> Color(0xFFB9D2FF)
                                },fontSize=11.sp,fontWeight=FontWeight.SemiBold
                            )
                        }
                    }
                }
                HorizontalDivider(color=Color(0xFF2A3B52))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Current precipitation",color=Color(0xFFB8C7DB),fontSize=11.sp,modifier=Modifier.weight(1f))
                    Text(data?.rainNowMm?.let { "${formatOne(it)} mm" } ?: "Unavailable",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold)
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("30-day rainfall total",color=Color(0xFFB8C7DB),fontSize=11.sp,modifier=Modifier.weight(1f))
                    Text(data?.rain30DaysMm?.let { "${formatOne(it)} mm" } ?: "Not published as a citywide total",color=Color(0xFF91A6C1),fontSize=10.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(19.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("OBSERVATION & SOURCE NOTES",color=Color(0xFFB9D2FF),fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                Text("Weather and air quality are model-derived estimates, not local sensor readings. Reservoir values are sourced from CMWSSB through Neer Vazhvu; water runway is the published no-rain scenario.",color=Color(0xFFC2D0E2),fontSize=10.sp,lineHeight=15.sp)
                Text(data?.checkedAt?.takeIf { it>0L }?.let { "Last checked: ${formatDashboardTimestamp(it)}" } ?: "Waiting for first data refresh",color=Color(0xFFE3EBF7),fontSize=11.sp,fontWeight=FontWeight.Medium)
                data?.weatherTime?.let { Text("Weather model time: $it",color=Color(0xFF91A6C1),fontSize=9.sp) }
                data?.airTime?.let { Text("Air-quality model time: $it",color=Color(0xFF91A6C1),fontSize=9.sp) }
                if(refreshMessage.isNotBlank()) Text(refreshMessage,color=Color(0xFFB9D2FF),fontSize=10.sp)
                if(data?.sourceErrors?.isNotEmpty()==true) Text(data.sourceErrors.joinToString("\n"),color=Color(0xFFFFC58E),fontSize=9.sp,lineHeight=13.sp)
            }
        }
        Button(onClick=onEnter,modifier=Modifier.fillMaxWidth().height(55.dp),shape=RoundedCornerShape(16.dp),
            colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFB9D2FF),contentColor=Color(0xFF09111C))) {
            Text("ENTER ECHO",fontWeight=FontWeight.Bold,letterSpacing=1.2.sp)
            Spacer(Modifier.width(9.dp)); Icon(Icons.Filled.ArrowForward,null)
        }
        Text("Developed by Tamilazhagan A",modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center,
            color=Color(0xFF91A6C1),fontSize=10.sp,letterSpacing=0.3.sp)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CityDataFeedRow(title:String,detail:String,source:String,cadence:String,status:String) {
    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(title,color=Color(0xFFE8EFF9),fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
            Text(status,color=when(status) {
                "LIVE" -> Color(0xFF8FE0B2)
                "DAILY" -> Color(0xFFB9D2FF)
                "NOT CONNECTED" -> Color(0xFFFFC58E)
                else -> Color(0xFFD5C6FF)
            },fontSize=8.sp,fontWeight=FontWeight.Bold,letterSpacing=0.5.sp)
        }
        Text(detail,color=Color(0xFFB8C7DB),fontSize=10.sp,lineHeight=14.sp)
        Text("$source · $cadence",color=Color(0xFF8198B3),fontSize=9.sp)
    }
}

@Composable
private fun CityMetricCard(modifier:Modifier,label:String,value:String,detail:String,icon:ImageVector) {
    Card(modifier.heightIn(min=123.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Icon(icon,null,tint=Color(0xFFB9D2FF),modifier=Modifier.size(15.dp)); Spacer(Modifier.width(6.dp))
                Text(label,color=Color(0xFFB8C7DB),fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=0.6.sp,maxLines=1)
            }
            Text(value,color=Color.White,fontSize=23.sp,fontWeight=FontWeight.Bold,maxLines=1)
            Text(detail,color=Color(0xFF91A6C1),fontSize=9.sp,lineHeight=12.sp,maxLines=2)
        }
    }
}
private fun chennaiGreeting(): String {
    val hour = java.util.Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning, Chennai explorer ☀️"
        in 12..16 -> "Good afternoon, city watcher 🌤️"
        in 17..20 -> "Good evening, Chennai insider 🌆"
        else -> "Still curious about the city? 🌙"
    }
}
private fun formatOne(value:Double)=String.format(Locale.US,"%.1f",value)
private fun formatCompact(value:Double)=if(value>=1000.0) String.format(Locale.US,"%,.0f",value) else String.format(Locale.US,"%.1f",value)
private fun currentDateLabel()=SimpleDateFormat("EEE, dd MMM",Locale.ENGLISH).apply { timeZone=TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
private fun formatDashboardTimestamp(ts:Long)=SimpleDateFormat("dd MMM yyyy · hh:mm a",Locale.ENGLISH).apply { timeZone=TimeZone.getTimeZone("Asia/Kolkata") }.format(Date(ts))
