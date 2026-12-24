package com.prism.personal

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

class EchoApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this@EchoApplication).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("echo_images")).maxSizeBytes(80L * 1024L * 1024L).build() }
        .respectCacheHeaders(false)
        .crossfade(false)
        .build()
}
