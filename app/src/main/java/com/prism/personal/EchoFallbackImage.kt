package com.prism.personal

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

private val EchoUrbanBackgrounds = intArrayOf(
    R.drawable.bg_urban_01_harbour_night,
    R.drawable.bg_urban_02_bridge_after_rain,
    R.drawable.bg_urban_03_narrow_urban_alley,
    R.drawable.bg_urban_04_city_skyline_storm,
    R.drawable.bg_urban_05_rainy_city_street,
    R.drawable.bg_urban_06_metro_viaduct,
    R.drawable.bg_urban_07_amber_tree_street,
    R.drawable.bg_urban_08_historic_district
)

@Composable
internal fun EchoFallbackImage(
    storyKey: String,
    modifier: Modifier = Modifier,
    fixedTileIndex: Int? = null
) {
    val imageIndex = remember(storyKey, fixedTileIndex) {
        fixedTileIndex?.coerceIn(0, EchoUrbanBackgrounds.lastIndex)
            ?: (storyKey.hashCode().and(Int.MAX_VALUE) % EchoUrbanBackgrounds.size)
    }
    Image(
        painter = painterResource(EchoUrbanBackgrounds[imageIndex]),
        contentDescription = "Dark urban editorial photograph",
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}
