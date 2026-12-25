package com.prism.personal

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlin.random.Random

@Composable
internal fun EchoFallbackImage(storyKey: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // A stable choice for each story/session key; the welcome screen supplies a
    // fresh key on each launch so its photographic backdrop changes per session.
    val imageId = remember(storyKey) {
        val photos = intArrayOf(
            R.drawable.airport_approach,
            R.drawable.city_approach,
            R.drawable.urban_canyon,
            R.drawable.moonlit_skyline,
            R.drawable.rainy_avenue,
            R.drawable.dusk_skyscrapers,
            R.drawable.neon_city,
            R.drawable.blue_hour_skyline
        )
        photos[Random.nextInt(photos.size)]
    }
    Image(
        painter = painterResource(id = imageId),
        contentDescription = "Cinematic city photograph",
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}
