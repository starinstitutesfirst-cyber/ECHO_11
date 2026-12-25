package com.prism.personal

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage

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

private fun loadDeviceDisplayImages(context: Context, folder: Uri?): List<Uri> {
    if (folder == null) return emptyList()
    return runCatching {
        val rootId = DocumentsContract.getTreeDocumentId(folder)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, rootId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        val found = mutableListOf<Pair<String, Uri>>()
        context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val mime = cursor.getString(mimeColumn).orEmpty()
                if (mime.startsWith("image/", ignoreCase = true)) {
                    val id = cursor.getString(idColumn)
                    val name = cursor.getString(nameColumn).orEmpty()
                    found += name to DocumentsContract.buildDocumentUriUsingTree(folder, id)
                }
            }
        }
        found.sortedBy { it.first.lowercase() }.map { it.second }
    }.getOrDefault(emptyList())
}

@Composable
internal fun EchoFallbackImage(
    storyKey: String,
    modifier: Modifier = Modifier,
    fixedTileIndex: Int? = null
) {
    val context = LocalContext.current
    val folderUri = remember {
        context.getSharedPreferences("echo_display_images", Context.MODE_PRIVATE)
            .getString("tree_uri", null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    val deviceImages = remember(folderUri, storyKey, fixedTileIndex) {
        loadDeviceDisplayImages(context, folderUri)
    }
    val imageIndex = remember(storyKey, fixedTileIndex, deviceImages.size) {
        fixedTileIndex?.coerceIn(0, (deviceImages.size.coerceAtLeast(1)) - 1)
            ?: (storyKey.hashCode().and(Int.MAX_VALUE) % deviceImages.size.coerceAtLeast(1))
    }
    if (deviceImages.isNotEmpty()) {
        AsyncImage(
            model = deviceImages[imageIndex],
            contentDescription = "Offline editorial background",
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        val builtInIndex = fixedTileIndex?.coerceIn(0, EchoUrbanBackgrounds.lastIndex)
            ?: (storyKey.hashCode().and(Int.MAX_VALUE) % EchoUrbanBackgrounds.size)
        Image(
            painter = painterResource(EchoUrbanBackgrounds[builtInIndex]),
            contentDescription = "Dark urban editorial photograph",
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    }
}
