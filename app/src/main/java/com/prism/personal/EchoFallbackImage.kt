package com.prism.personal

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlin.random.Random

@Composable
internal fun EchoFallbackImage(storyKey:String, modifier:Modifier=Modifier) {
    val context=LocalContext.current
    val tileIndex=remember(storyKey) { Random.nextInt(8) }
    val tile=remember(context,tileIndex) {
        runCatching {
            val sheet=BitmapFactory.decodeResource(context.resources,R.drawable.echo_urban_fallbacks)
            val tw=sheet.width/4
            val th=sheet.height/2
            Bitmap.createBitmap(sheet,(tileIndex%4)*tw,(tileIndex/4)*th,tw,th).also { sheet.recycle() }.asImageBitmap()
        }.getOrNull()
    }
    if(tile!=null) Image(bitmap=tile,contentDescription="Dark urban editorial photograph",modifier=modifier,contentScale=ContentScale.Crop)
    else Image(painter=painterResource(R.drawable.echo_news_placeholder),contentDescription="ECHO image fallback",modifier=modifier,contentScale=ContentScale.Crop)
}
