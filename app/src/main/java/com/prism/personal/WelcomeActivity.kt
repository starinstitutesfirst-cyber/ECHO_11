package com.prism.personal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NightsStay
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
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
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
    val refreshDashboard:()->Unit = {
        if(!refreshing) scope.launch {
            refreshing=true
            try {
                snapshot=withContext(Dispatchers.IO) { ChennaiDashboardRepository.refresh(context) }
                refreshMessage="Updated just now"
            } catch (_:Exception) {
                refreshMessage="Showing last saved readings · some sources did not respond"
            } finally { refreshing=false }
        }
    }
    LaunchedEffect(Unit) { refreshDashboard() }
    val data=snapshot
    val storage=data?.reservoirStorageMcft?.let(::formatCompact) ?: "—"
    val capacity=data?.reservoirCapacityMcft?.let(::formatCompact) ?: "—"
    val fullness=data?.reservoirFullnessPct?.let { String.format(Locale.US,"%.1f%%",it) } ?: "—"
    val temperature=data?.temperatureC?.let { "${it.toInt()}°C" } ?: "—"
    val aqi=data?.modelAqi?.toString() ?: "—"
    val muted=Color(0xFFB4C2D4)
    val blue=Color(0xFF66CFFF)
    val green=Color(0xFF6DE0B5)
    val photos=listOf(
        "https://images.unsplash.com/photo-1519501025264-65ba15a82390?w=900&q=88",
        "https://images.unsplash.com/photo-1477959858617-67f85cf4f1df?w=900&q=88",
        "https://images.unsplash.com/photo-1449824913935-59a10b8d2000?w=900&q=88",
        "https://images.unsplash.com/photo-1514565131-fce0801e5785?w=900&q=88",
        "https://images.unsplash.com/photo-1480714378408-67cf0d13bc1b?w=900&q=88",
        "https://images.unsplash.com/photo-1511818966892-d7d671e672a2?w=900&q=88",
        "https://images.unsplash.com/photo-1519608487953-e999c86e7455?w=900&q=88",
        "https://images.unsplash.com/photo-1518005020951-eccb494ad742?w=900&q=88"
    )
    Box(Modifier.fillMaxSize().background(Color(0xFF050B13))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal=16.dp).padding(top=12.dp,bottom=104.dp),
            verticalArrangement=Arrangement.spacedBy(17.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.width(5.dp).height(42.dp).clip(RoundedCornerShape(5.dp)).background(blue))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("ECHO",color=Color.White,fontSize=27.sp,fontWeight=FontWeight.Black,letterSpacing=3.sp)
                        Text("URBAN INTELLIGENCE",color=muted,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=2.sp)
                    }
                }
                IconButton(onClick={refreshDashboard()},enabled=!refreshing) {
                    if(refreshing) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=blue)
                    else Icon(Icons.Filled.Refresh,null,tint=Color.White)
                }
                Surface(color=Color(0xFF14283A),shape=RoundedCornerShape(28.dp),modifier=Modifier.clickable { onEnter() }) {
                    Row(Modifier.padding(horizontal=13.dp,vertical=11.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Filled.Apps,null,tint=Color.White,modifier=Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp)); Text("Topics",color=Color.White,fontSize=12.sp,fontWeight=FontWeight.Bold)
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(480.dp).clip(RoundedCornerShape(26.dp))) {
                SubcomposeAsyncImage(model=ImageRequest.Builder(context).data("https://upload.wikimedia.org/wikipedia/commons/thumb/f/ff/Chennai_Central_%28Front_Entrance_at_Night_time%29.jpg/1280px-Chennai_Central_%28Front_Entrance_at_Night_time%29.jpg").crossfade(true).build(),
                    contentDescription="MGR Chennai Central illuminated at night",modifier=Modifier.fillMaxSize(),
                    contentScale=androidx.compose.ui.layout.ContentScale.Crop,
                    loading={ EchoFallbackImage("welcome-chennai-central",Modifier.fillMaxSize(),fixedTileIndex=0) },
                    error={ EchoFallbackImage("welcome-chennai-central",Modifier.fillMaxSize(),fixedTileIndex=0) },
                    success={ SubcomposeAsyncImageContent() })
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x18030A13),Color(0x4D030A13),Color(0xF2050B13)))))
                Column(Modifier.fillMaxSize().padding(20.dp),verticalArrangement=Arrangement.SpaceBetween) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(currentDateLabel().uppercase(Locale.ENGLISH),color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                            Spacer(Modifier.height(20.dp))
                            Text(chennaiGreeting(),color=Color.White,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
                            Text("Tamilazhagan A",color=Color(0xFFFFD18E),fontSize=29.sp,fontWeight=FontWeight.ExtraBold)
                        }
                        Surface(color=Color(0xAA101C2B),shape=RoundedCornerShape(30.dp)) {
                            Row(Modifier.padding(horizontal=11.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(green))
                                Spacer(Modifier.width(6.dp)); Text("CHENNAI",color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold)
                            }
                        }
                    }
                    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text("A city in motion.\nA thousand stories.",color=Color.White,fontSize=36.sp,lineHeight=39.sp,fontWeight=FontWeight.Black)
                        Text("Big city energy. Bigger planning questions. Let's decode Chennai. ✦",color=Color(0xFFE6EDF7),fontSize=13.sp,lineHeight=19.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Surface(color=Color(0x77202F42),shape=RoundedCornerShape(30.dp)) {
                                Row(Modifier.padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Icon(Icons.Filled.LocationOn,null,tint=blue,modifier=Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp)); Text("Chennai",color=Color.White,fontSize=10.sp)
                                }
                            }
                            Surface(color=Color(0x77202F42),shape=RoundedCornerShape(30.dp)) {
                                Row(Modifier.padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Icon(Icons.Filled.NightsStay,null,tint=Color(0xFFFFD18E),modifier=Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp)); Text("City briefing",color=Color.White,fontSize=10.sp)
                                }
                            }
                        }
                        Surface(color=Color(0xE60C1725),shape=RoundedCornerShape(18.dp)) {
                            Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(temperature,color=Color.White,fontSize=29.sp,fontWeight=FontWeight.ExtraBold)
                                    Text("CHENNAI · CURRENT TEMPERATURE",color=muted,fontSize=8.sp,fontWeight=FontWeight.Bold)
                                }
                                Button(onClick=onEnter,shape=RoundedCornerShape(13.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFFFD18E),contentColor=Color(0xFF050B13))) {
                                    Text("ENTER ECHO",fontSize=11.sp,fontWeight=FontWeight.ExtraBold)
                                    Spacer(Modifier.width(5.dp)); Icon(Icons.Filled.ArrowForward,null,modifier=Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("THE CITY, RIGHT NOW",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.ExtraBold)
                    Text("Live conditions · published city indicators",color=muted,fontSize=10.sp)
                }
                Text(refreshMessage.ifBlank { "SOURCE DATA" },color=green,fontSize=9.sp,fontWeight=FontWeight.Bold)
            }
            Card(Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri("https://open-meteo.com/en/docs") } },
                colors=CardDefaults.cardColors(containerColor=Color(0xCC101C2B)),shape=RoundedCornerShape(19.dp)) {
                Row(Modifier.padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("⛅",fontSize=27.sp)
                    Column(Modifier.weight(1f).padding(start=9.dp)) {
                        Text(temperature,color=Color.White,fontSize=23.sp,fontWeight=FontWeight.ExtraBold)
                        Text("Feels like ${data?.feelsLikeC?.let { "${it.toInt()}°" } ?: "—"}",color=muted,fontSize=10.sp)
                    }
                    WeatherMini("💧",data?.humidityPct?.let { "${it}%" } ?: "—","Humidity")
                    WeatherMini("≋",data?.windKmh?.let { "${formatOne(it)} km/h" } ?: "—","Wind")
                    WeatherMini("AQI",aqi,"Air")
                }
            }

            Row(horizontalArrangement=Arrangement.spacedBy(11.dp)) {
                PhotoDataCard(Modifier.weight(1f),context,photos[2],"RESERVOIR STORAGE","${storage} MCFT","${fullness} of ${capacity} MCFT","https://www.neervazhvu.org/chennai",blue,uriHandler)
                PhotoDataCard(Modifier.weight(1f),context,photos[3],"WATER RUNWAY",data?.waterDaysWorstCase?.let { "${formatCompact(it)} days" } ?: "—","Worst-case · no-rain scenario","https://www.neervazhvu.org/chennai",green,uriHandler)
            }

            Card(Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri("https://www.neervazhvu.org/chennai") } },
                colors=CardDefaults.cardColors(containerColor=Color(0xCC101C2B)),shape=RoundedCornerShape(20.dp)) {
                Box {
                    AsyncImage(model=ImageRequest.Builder(context).data(photos[3]).crossfade(true).build(),contentDescription="Rain over Chennai catchment",
                        modifier=Modifier.fillMaxWidth().height(174.dp),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
                    Box(Modifier.fillMaxWidth().height(174.dp).background(Brush.horizontalGradient(listOf(Color(0xF205101C),Color(0xB805101C),Color(0x5005101C)))))
                    Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("CATCHMENT RAINFALL",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.weight(1f))
                            Text("30-DAY DEVIATION",color=blue,fontSize=8.sp,fontWeight=FontWeight.Bold)
                        }
                        val rows=data?.catchmentRainfall.orEmpty()
                        if(rows.isEmpty()) Text("No published rainfall reading available",color=Color(0xFFFFC58E),fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                        else rows.take(4).chunked(2).forEach { pair ->
                            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                pair.forEach { rain ->
                                    Column(Modifier.weight(1f)) {
                                        Text(rain.name,color=Color(0xFFDCE7F5),fontSize=9.sp)
                                        Text(rain.anomalyPct?.let { "${if(it>0) "+" else ""}${formatOne(it)}%" } ?: rain.status ?: "—",
                                            color=if((rain.anomalyPct ?: 0.0)<0) Color(0xFFFFA1A1) else green,fontSize=17.sp,fontWeight=FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                        Text("Source: Neer Vazhvu · ${data?.catchmentRainfallDate ?: "date unavailable"}",color=muted,fontSize=9.sp)
                    }
                }
            }

            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("CITY PULSE",color=Color.White,fontSize=17.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.weight(1f))
                Text("Daily & live indicators",color=muted,fontSize=10.sp)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                PhotoPulseCard(context,photos[1],"METRO\nRIDERSHIP","Rail & transit","https://chennaimetrorail.org/")
                PhotoPulseCard(context,photos[4],"AIR\nQUALITY","PM2.5 · ${aqi} AQI","https://air-quality-api.open-meteo.com/")
                PhotoPulseCard(context,photos[5],"CITY\nCRIME","Official statistics","https://eservices.tnpolice.gov.in/")
                PhotoPulseCard(context,photos[6],"WATER\nSTATUS","Reservoir dashboard","https://www.neervazhvu.org/chennai")
                PhotoPulseCard(context,photos[7],"RAINFALL\nUPDATE","Catchment data","https://www.neervazhvu.org/chennai")
            }

            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("WATER SECURITY",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.ExtraBold)
                    Text("Chennai reservoir system · CMWSSB",color=muted,fontSize=10.sp)
                }
                Text(fullness,color=blue,fontSize=18.sp,fontWeight=FontWeight.Bold)
            }
            Card(Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri("https://www.neervazhvu.org/chennai") } },
                colors=CardDefaults.cardColors(containerColor=Color(0xCC101C2B)),shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("${storage} MCFT stored",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.weight(1f))
                        Text("of ${capacity} MCFT",color=muted,fontSize=10.sp)
                    }
                    val pct=(data?.reservoirFullnessPct ?: 0.0).coerceIn(0.0,100.0).toFloat()
                    LinearProgressIndicator(progress={pct/100f},modifier=Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(9.dp)),color=blue,trackColor=Color(0xFF29394B))
                    Text("Reservoir data date · ${data?.reservoirDataDate ?: "unavailable"}",color=muted,fontSize=9.sp)
                }
            }
            Text("Developed by Tamilazhagan A",Modifier.fillMaxWidth(),color=muted,fontSize=10.sp,textAlign=TextAlign.Center)
        }

        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal=14.dp,vertical=8.dp),
            color=Color(0xF20B1420),shape=RoundedCornerShape(23.dp),border=androidx.compose.foundation.BorderStroke(1.dp,Color(0x443D536B)),shadowElevation=10.dp) {
            Row(Modifier.fillMaxWidth().padding(vertical=9.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                BottomNavItem(Icons.Filled.Home,"Discover",true,onEnter)
                BottomNavItem(Icons.Filled.BookmarkBorder,"Saved",false,onEnter)
                BottomNavItem(Icons.Filled.History,"History",false,onEnter)
                BottomNavItem(Icons.Filled.Settings,"Settings",false,onEnter)
            }
        }
    }
}

@Composable
private fun WeatherMini(icon:String,value:String,label:String) {
    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(horizontal=5.dp)) {
        Text(icon,color=Color(0xFFB9D2FF),fontSize=15.sp,fontWeight=FontWeight.Bold)
        Text(value,color=Color.White,fontSize=11.sp,fontWeight=FontWeight.Bold)
        Text(label,color=Color(0xFF9FB0C5),fontSize=8.sp)
    }
}

@Composable
private fun PhotoDataCard(modifier:Modifier,context:android.content.Context,imageUrl:String,title:String,value:String,detail:String,source:String,accent:Color,uriHandler:androidx.compose.ui.platform.UriHandler) {
    Card(modifier.clickable { runCatching { uriHandler.openUri(source) } },colors=CardDefaults.cardColors(containerColor=Color(0xFF101C2B)),shape=RoundedCornerShape(18.dp)) {
        Box {
            AsyncImage(model=ImageRequest.Builder(context).data(imageUrl).crossfade(true).build(),contentDescription=title,modifier=Modifier.fillMaxWidth().height(170.dp),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxWidth().height(170.dp).background(Brush.verticalGradient(listOf(Color(0x33030A13),Color(0xF0050B13)))))
            Column(Modifier.fillMaxWidth().height(170.dp).padding(13.dp),verticalArrangement=Arrangement.Bottom) {
                Text(title,color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold,letterSpacing=.7.sp)
                Text(value,color=Color.White,fontSize=21.sp,fontWeight=FontWeight.ExtraBold,maxLines=1)
                Text(detail,color=Color(0xFFD1DCEB),fontSize=9.sp,maxLines=2)
                Spacer(Modifier.height(7.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(4.dp)).background(accent.copy(alpha=.7f)))
            }
        }
    }
}

@Composable
private fun PhotoPulseCard(context:android.content.Context,imageUrl:String,title:String,detail:String,source:String) {
    val uriHandler=LocalUriHandler.current
    Card(Modifier.width(132.dp).height(160.dp).clickable { runCatching { uriHandler.openUri(source) } },
        colors=CardDefaults.cardColors(containerColor=Color(0xFF101C2B)),shape=RoundedCornerShape(17.dp)) {
        Box {
            AsyncImage(model=ImageRequest.Builder(context).data(imageUrl).crossfade(true).build(),contentDescription=title,modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33030A13),Color(0xF0050B13)))))
            Column(Modifier.fillMaxSize().padding(12.dp),verticalArrangement=Arrangement.Bottom) {
                Text(title,color=Color.White,fontSize=13.sp,lineHeight=15.sp,fontWeight=FontWeight.ExtraBold)
                Spacer(Modifier.height(5.dp)); Text(detail,color=Color(0xFFD0DCEC),fontSize=9.sp)
                Text("↗",color=Color(0xFFB9D2FF),fontSize=17.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.End,modifier=Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun BottomNavItem(icon:ImageVector,label:String,selected:Boolean,onClick:()->Unit) {
    Column(Modifier.width(72.dp).clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(vertical=5.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Icon(icon,null,tint=if(selected) Color(0xFF66CFFF) else Color(0xFFB8C7D8),modifier=Modifier.size(23.dp))
        Text(label,color=if(selected) Color(0xFF66CFFF) else Color(0xFFD6DFEA),fontSize=9.sp,fontWeight=if(selected) FontWeight.Bold else FontWeight.Medium)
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
        in 5..11 -> "Good morning, early bird ☀️"
        in 12..16 -> "Good afternoon, city explorer 🌤️"
        in 17..20 -> "Good evening, you night owl 🌙"
        else -> "Still awake, you night owl? 🌙"
    }
}
private fun formatOne(value:Double)=String.format(Locale.US,"%.1f",value)
private fun formatCompact(value:Double)=if(value>=1000.0) String.format(Locale.US,"%,.0f",value) else String.format(Locale.US,"%.1f",value)
private fun currentDateLabel()=SimpleDateFormat("EEE, dd MMM",Locale.ENGLISH).apply { timeZone=TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
private fun formatDashboardTimestamp(ts:Long)=SimpleDateFormat("dd MMM yyyy · hh:mm a",Locale.ENGLISH).apply { timeZone=TimeZone.getTimeZone("Asia/Kolkata") }.format(Date(ts))
