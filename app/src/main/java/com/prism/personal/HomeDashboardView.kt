package com.prism.personal

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val HomeInk = Color(0xFF080D17)
private val HomePanel = Color(0xFF17263A)
private val HomeBlue = Color(0xFFB7D2FF)
private val HomeText = Color(0xFFF2F6FC)
private val HomeMuted = Color(0xFFB9C7D8)

internal fun randomEchoPlaceholder(): Int = listOf(
    R.drawable.echo_placeholder_metro,
    R.drawable.echo_placeholder_traffic,
    R.drawable.echo_placeholder_reservoir,
    R.drawable.echo_placeholder_skyline,
    R.drawable.echo_placeholder_coast,
    R.drawable.echo_placeholder_urban_road
).random()

@Composable
internal fun HomeDashboardView(
    snapshot: ChennaiDashboardSnapshot?,
    refreshing: Boolean,
    error: String,
    onRefresh: () -> Unit,
    onDiscover: () -> Unit,
    onSaved: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit
) {
    val heroPhoto = remember { randomEchoPlaceholder() }
    val date = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.ENGLISH).format(Date())
    val greeting = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning."
        in 12..16 -> "Good afternoon."
        else -> "Good evening."
    }

    Column(Modifier.fillMaxSize().background(HomeInk).statusBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ECHO", color = HomeText, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 2.2.sp)
                        Text("CHENNAI · URBAN INTELLIGENCE", color = HomeMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    }
                    IconButton(onClick = onRefresh) {
                        if (refreshing) Text("…", color = HomeBlue, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        else Icon(Icons.Default.Refresh, "Refresh dashboard", tint = HomeBlue)
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(22.dp))) {
                    Image(
                        painter = painterResource(heroPhoto),
                        contentDescription = "Chennai city at dusk",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(listOf(Color(0xD908101C), Color(0x66101A2A), Color(0x19101828)))
                        )
                    )
                    Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                        Text(greeting, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("$date · Chennai", color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp)
                    }
                }
            }
            item {
                Text("CITY PULSE", color = HomeBlue, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    MetricCard(
                        title = "WEATHER",
                        value = snapshot?.temperatureC?.let { "${it.toInt()}°C" } ?: "—",
                        detail = listOfNotNull(
                            snapshot?.weatherLabel,
                            snapshot?.humidityPct?.let { "${it}% humidity" }
                        ).joinToString(" · ").ifBlank { "Current conditions unavailable" },
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = "AIR QUALITY",
                        value = snapshot?.aqi?.toString() ?: "—",
                        detail = snapshot?.pm25?.let { "PM2.5 ${String.format(Locale.US, "%.1f", it)} µg/m³" } ?: "US AQI · unavailable",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    MetricCard(
                        title = "WATER RUNWAY",
                        value = snapshot?.waterDaysLeft?.let { "${it} days+" } ?: "—",
                        detail = when {
                            snapshot?.worstCaseDays != null -> "No-rain scenario: ${snapshot.worstCaseDays} days"
                            snapshot?.currentTrend != null -> "Current trend: ${snapshot.currentTrend}"
                            else -> "Neer Vazhvu estimate"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = "RESERVOIR STORAGE",
                        value = snapshot?.reservoirFillPct?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "—",
                        detail = if (snapshot?.reservoirStorageMcft != null && snapshot.reservoirCapacityMcft != null) {
                            "${snapshot.reservoirStorageMcft.toInt()} / ${snapshot.reservoirCapacityMcft.toInt()} MCFT"
                        } else "Six-reservoir combined storage",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Surface(color = HomePanel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("CHENNAI WATER STATUS", color = HomeBlue, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                        Text(
                            snapshot?.reservoirFillPct?.let { "Combined reservoirs are ${String.format(Locale.US, "%.1f", it)}% full." }
                                ?: "Reservoir observations are currently unavailable.",
                            color = HomeText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Reading: ${snapshot?.reservoirDate ?: snapshot?.waterDate ?: "Not available"}",
                            color = HomeMuted, fontSize = 10.sp
                        )
                        if (snapshot?.reservoirs.orEmpty().isNotEmpty()) {
                            Spacer(Modifier.height(3.dp))
                            snapshot!!.reservoirs.forEach { reservoir ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(reservoir.name, color = HomeText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        Text(
                                            "${String.format(Locale.US, "%.1f", reservoir.fillPct)}% · ${reservoir.storageMcft.toInt()}/${reservoir.capacityMcft.toInt()} MCFT",
                                            color = HomeMuted, fontSize = 10.sp
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF32445C))) {
                                        Box(
                                            Modifier.fillMaxWidth((reservoir.fillPct / 100.0).toFloat().coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .background(HomeBlue, RoundedCornerShape(8.dp))
                                        )
                                    }
                                }
                            }
                        } else {
                            Text("Six reservoir levels are published by Neer Vazhvu from CMWSSB's daily reading.", color = HomeMuted, fontSize = 11.sp)
                        }
                        Text("Source: Neer Vazhvu · CMWSSB", color = HomeMuted, fontSize = 10.sp)
                    }
                }
            }
            item {
                Surface(color = HomePanel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("RAINFALL", color = HomeBlue, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(snapshot?.rainfall30dMm?.let { String.format(Locale.US, "%.1f", it) } ?: "—", color = HomeText, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                            Text(" mm · last 30 days", color = HomeMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 7.dp, bottom = 5.dp))
                        }
                        Text("Source: Neer Vazhvu · Open-Meteo / NASA POWER", color = HomeMuted, fontSize = 10.sp)
                    }
                }
            }
            item {
                if (error.isNotBlank()) Text(error, color = Color(0xFFFFC1B8), fontSize = 11.sp)
                Text(
                    "Weather: ${snapshot?.weatherUpdatedAt ?: "—"} · Air: ${snapshot?.airUpdatedAt ?: "—"} · Dashboard fetched ${snapshot?.fetchedAt?.takeIf { it > 0 }?.let { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH).format(Date(it)) } ?: "—"}",
                    color = HomeMuted, fontSize = 9.sp, lineHeight = 13.sp
                )
                Text(
                    "DEVELOPED BY TAMILAZHAGAN A",
                    color = HomeBlue,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    textAlign = TextAlign.Center
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Color(0xEE111E2D)).navigationBarsPadding().padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeNavItem("Home", Icons.Default.Home, true) {}
            HomeNavItem("Discover", Icons.Default.Explore, false, onDiscover)
            HomeNavItem("Saved", Icons.Default.BookmarkBorder, false, onSaved)
            HomeNavItem("History", Icons.Default.History, false, onHistory)
            HomeNavItem("Settings", Icons.Default.Settings, false, onSettings)
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = HomePanel, shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = HomeBlue, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.1.sp)
            Text(value, color = HomeText, fontSize = 27.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = HomeMuted, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HomeNavItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = if (selected) HomeBlue else HomeMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = if (selected) Color.White else HomeMuted, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}
