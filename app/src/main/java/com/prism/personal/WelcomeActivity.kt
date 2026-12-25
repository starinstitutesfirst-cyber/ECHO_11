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
import androidx.compose.ui.platform.LocalUriHandler
import coil.compose.AsyncImage
import coil.request.ImageRequest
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
    val uriHandler=LocalUriHandler.current
    val scope=rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(ChennaiDashboardRepository.readCache(context)) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshMessage by remember { mutableStateOf("") }
    val heroBackdropKey=remember { "echo-home-${System.currentTimeMillis()}-${Random.nextInt()}" }

    val refreshDashboard:()->Unit = {
        if(!refreshing) scope.launch {
            refreshing=true
            refreshMessage=""
            try {
                snapshot=withContext(Dispatchers.IO) { ChennaiDashboardRepository.refresh(context) }
                refreshMessage="Updated just now"
            } catch (_:Exception) {
                refreshMessage="Some sources did not respond · showing last saved readings"
            } finally { refreshing=false }
        }
    }
    LaunchedEffect(Unit) { refreshDashboard() }

    val data=snapshot
    val storage=data?.reservoirStorageMcft?.let(::formatCompact) ?: "—"
    val capacity=data?.reservoirCapacityMcft?.let(::formatCompact) ?: "—"
    val fullness=data?.reservoirFullnessPct?.let { String.format(Locale.US,"%.1f%%",it) } ?: "—"
    val temperature=data?.temperatureC?.let { "${it.toInt()}°" } ?: "—"
    val aqi=data?.modelAqi?.toString() ?: "—"
    val bg=Color(0xFF080F19)
    val panel=Color(0xFF111E2D)
    val muted=Color(0xFF9FB0C5)
    val blue=Color(0xFFB9D2FF)
    val green=Color(0xFF8FE0B2)

    Column(
        Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=12.dp),
        verticalArrangement=Arrangement.spacedBy(17.dp)
    ) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ECHO",color=Color.White,fontSize=27.sp,fontWeight=FontWeight.Black,letterSpacing=3.sp)
                Text("URBAN INTELLIGENCE",color=muted,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=2.sp)
            }
            Surface(color=Color(0xFF14283A),shape=RoundedCornerShape(30.dp)) {
                Row(Modifier.padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(green))
                    Spacer(Modifier.width(7.dp))
                    Text("CHENNAI · CITY PULSE",color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=.5.sp)
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(405.dp).clip(RoundedCornerShape(27.dp))) {
            AsyncImage(model=ImageRequest.Builder(context).data("https://upload.wikimedia.org/wikipedia/commons/thumb/f/ff/Chennai_Central_%28Front_Entrance_at_Night_time%29.jpg/1280px-Chennai_Central_%28Front_Entrance_at_Night_time%29.jpg").crossfade(true).build(),contentDescription="MGR Chennai Central at night",modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop,placeholder=androidx.compose.ui.res.painterResource(R.drawable.echo_news_placeholder),error=androidx.compose.ui.res.painterResource(R.drawable.echo_news_placeholder))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color(0x12040A12),Color(0x38040A12),Color(0xF0080F19))
            )))
            Column(Modifier.fillMaxSize().padding(21.dp),verticalArrangement=Arrangement.SpaceBetween) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(currentDateLabel().uppercase(Locale.ENGLISH),color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                    Spacer(Modifier.weight(1f))
                    Surface(color=Color(0x66202D3D),shape=RoundedCornerShape(30.dp)) {
                        Text("DAILY BRIEFING",Modifier.padding(horizontal=10.dp,vertical=7.dp),color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                    }
                }
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("Greetings Tamilazhagan A",color=Color(0xFFFFD5B0),fontSize=15.sp,fontWeight=FontWeight.Bold)
                    Text("Chennai,\nin perspective.",color=Color.White,fontSize=39.sp,lineHeight=42.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=(-1.1).sp)
                    Text("Big city energy. Bigger planning questions. Let's decode Chennai.",color=Color(0xFFE0E8F3),fontSize=13.sp,lineHeight=19.sp)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(temperature,color=Color.White,fontSize=34.sp,fontWeight=FontWeight.ExtraBold)
                            Text("CURRENT TEMPERATURE",color=Color(0xFFD0DCEC),fontSize=8.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                        }
                        Surface(color=blue,shape=RoundedCornerShape(14.dp),modifier=Modifier.height(48.dp).clickable { onEnter() }) {
                            Row(Modifier.padding(horizontal=17.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text("OPEN ECHO",color=bg,fontSize=11.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=.8.sp)
                                Spacer(Modifier.width(9.dp))
                                Icon(Icons.Filled.ArrowForward,null,tint=bg,modifier=Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }

        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CITY SNAPSHOT · CHENNAI CENTRAL PHOTO: SAMEER2905 / CC BY-SA 4.0",modifier=Modifier.clickable { runCatching { uriHandler.openUri("https://commons.wikimedia.org/wiki/File:Chennai_Central_(Front_Entrance_at_Night_time).jpg") } },color=blue,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=1.1.sp)
                Text("Key indicators · Chennai",color=muted,fontSize=10.sp)
            }
            IconButton(onClick={ refreshDashboard() },enabled=!refreshing) {
                if(refreshing) CircularProgressIndicator(Modifier.size(19.dp),strokeWidth=2.dp,color=blue)
                else Icon(Icons.Filled.Refresh,null,tint=blue)
            }
        }

        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"AIR QUALITY · AQI",aqi,
                data?.pm25?.let { "PM2.5 · ${formatOne(it)} µg/m³" } ?: "PM2.5 unavailable",Icons.Filled.Air,"https://air-quality-api.open-meteo.com/")
            CityMetricCard(Modifier.weight(1f),"RESERVOIR STORAGE",storage,
                if(data?.reservoirFullnessPct!=null) "$fullness of $capacity MCFT" else "Reading unavailable",Icons.Filled.WaterDrop,"https://www.neervazhvu.org/chennai")
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"WATER RUNWAY",
                data?.waterDaysWorstCase?.let { "${formatCompact(it)} days" } ?: "—",
                "Worst-case · no-rain scenario",Icons.Filled.Cloud,"https://www.neervazhvu.org/chennai")
            CityMetricCard(Modifier.weight(1f),"RAINFALL · 30 DAYS",
                data?.rain30DaysMm?.let { "${formatOne(it)} mm" } ?: "—",
                data?.catchmentRainfallDate?.let { "Catchment reading · $it" } ?: "Neer Vazhvu published data",Icons.Filled.WbSunny,"https://www.neervazhvu.org/chennai")
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CityMetricCard(Modifier.weight(1f),"HUMIDITY",data?.humidityPct?.let { "$it%" } ?: "—",
                "Relative humidity",Icons.Filled.Cloud,"https://open-meteo.com/en/docs")
            CityMetricCard(Modifier.weight(1f),"WIND SPEED",data?.windKmh?.let { "${formatOne(it)} km/h" } ?: "—",
                data?.rainNowMm?.let { "Precipitation · ${formatOne(it)} mm" } ?: "Current conditions",Icons.Filled.Air,"https://open-meteo.com/en/docs")
        }

        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=panel),shape=RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("WATER SECURITY",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold,letterSpacing=.8.sp)
                        Text("Chennai reservoir system · CMWSSB",color=muted,fontSize=10.sp)
                    }
                    Text(fullness,color=blue,fontSize=19.sp,fontWeight=FontWeight.Bold)
                }
                val pct=(data?.reservoirFullnessPct ?: 0.0).coerceIn(0.0,100.0).toFloat()
                LinearProgressIndicator(progress={pct/100f},modifier=Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(9.dp)),
                    color=blue,trackColor=Color(0xFF29394B))
                Row(verticalAlignment=Alignment.Bottom) {
                    Text(storage,color=Color.White,fontSize=27.sp,fontWeight=FontWeight.ExtraBold)
                    Spacer(Modifier.width(6.dp))
                    Text("MCFT stored",color=muted,fontSize=10.sp,modifier=Modifier.padding(bottom=5.dp))
                    Spacer(Modifier.weight(1f))
                    Text("Capacity $capacity MCFT",color=muted,fontSize=9.sp)
                }
                HorizontalDivider(color=Color(0xFF2B3B4E))
                val reservoirs=data?.reservoirs.orEmpty()
                listOf("Chembarambakkam","Red Hills (Puzhal)","Poondi","Veeranam","Kannankottai","Cholavaram").forEach { name ->
                    val item=reservoirs.firstOrNull { it.name.equals(name,true) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(name,color=Color(0xFFE5ECF7),fontSize=11.sp,modifier=Modifier.weight(1f))
                        Text(item?.storageMcft?.let { "${formatCompact(it)} MCFT" } ?: "—",
                            color=if(item?.storageMcft==null) muted else Color.White,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
                    }
                }
                Text("Reading date: ${data?.reservoirDataDate ?: "unavailable"}",color=muted,fontSize=9.sp)
            }
        }

        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=panel),shape=RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("CATCHMENT RAINFALL",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold,letterSpacing=.7.sp)
                        Text("30-day deviation from seasonal normal",color=muted,fontSize=10.sp)
                    }
                    Icon(Icons.Filled.Cloud,null,tint=blue,modifier=Modifier.size(21.dp))
                }
                val rainRows=data?.catchmentRainfall.orEmpty()
                if(rainRows.isEmpty()) {
                    Text("No published rainfall reading available",color=Color(0xFFFFC58E),fontSize=13.sp,fontWeight=FontWeight.SemiBold)
                    Text("The dashboard will retain the last successful source reading and retry on refresh.",color=muted,fontSize=10.sp,lineHeight=15.sp)
                } else rainRows.forEach { rain ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(rain.name,color=Color(0xFFE5ECF7),fontSize=11.sp,modifier=Modifier.weight(1f))
                        Text(listOfNotNull(rain.status?.replaceFirstChar { it.uppercase() },
                            rain.anomalyPct?.let { "${if(it>0) "+" else "−"}${formatOne(kotlin.math.abs(it))}%" }).joinToString(" · ").ifBlank { "—" },
                            color=when { rain.anomalyPct==null -> muted; rain.anomalyPct<0 -> Color(0xFFFFA6A6); else -> green },
                            fontSize=11.sp,fontWeight=FontWeight.Bold)
                    }
                }
                HorizontalDivider(color=Color(0xFF2B3B4E))
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Current precipitation",color=muted,fontSize=11.sp,modifier=Modifier.weight(1f))
                    Text(data?.rainNowMm?.let { "${formatOne(it)} mm" } ?: "—",color=Color.White,fontSize=12.sp,fontWeight=FontWeight.Bold)
                }
                Text("Source: Neer Vazhvu · ${data?.catchmentRainfallDate ?: "date unavailable"}",color=muted,fontSize=9.sp)
            }
        }

        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color(0xFF102638)),shape=RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text("DATA PROVENANCE",color=blue,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                Text("Weather and air quality are model-derived estimates. Reservoir and catchment figures are published source data; water runway is a no-rain scenario, not a guarantee.",color=Color(0xFFC2D0E2),fontSize=10.sp,lineHeight=15.sp)
                Text(data?.checkedAt?.takeIf { it>0L }?.let { "Last checked · ${formatDashboardTimestamp(it)}" } ?: "Waiting for first data refresh",
                    color=Color(0xFFDCE7F5),fontSize=10.sp,fontWeight=FontWeight.Medium)
                if(refreshMessage.isNotBlank()) Text(refreshMessage,color=blue,fontSize=10.sp)
                data?.sourceErrors?.takeIf { it.isNotEmpty() }?.forEach { Text(it,color=Color(0xFFFFC58E),fontSize=9.sp,lineHeight=13.sp) }
            }
        }

        Button(onClick=onEnter,modifier=Modifier.fillMaxWidth().height(56.dp),shape=RoundedCornerShape(16.dp),
            colors=ButtonDefaults.buttonColors(containerColor=blue,contentColor=bg)) {
            Text("ENTER ECHO",fontWeight=FontWeight.ExtraBold,letterSpacing=1.2.sp)
            Spacer(Modifier.width(9.dp)); Icon(Icons.Filled.ArrowForward,null)
        }
        Text("Developed by Tamilazhagan A",modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center,
            color=muted,fontSize=10.sp,letterSpacing=.3.sp)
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
private fun CityMetricCard(modifier:Modifier,label:String,value:String,detail:String,icon:ImageVector,sourceUrl:String) {
    val uriHandler=LocalUriHandler.current
    Card(modifier.heightIn(min=123.dp).clickable { runCatching { uriHandler.openUri(sourceUrl) } },colors=CardDefaults.cardColors(containerColor=Color(0xFF142033)),shape=RoundedCornerShape(18.dp)) {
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
