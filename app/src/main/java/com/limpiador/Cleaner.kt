package com.limpiador

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File

enum class Category(val titulo: String, val preseleccionada: Boolean) {
    TEMPORALES("Archivos temporales y logs", true),
    MINIATURAS("Miniaturas en caché", true),
    APK("Instaladores APK", false),
    GRANDES("Archivos grandes (+100 MB)", false)
}

data class Item(val path: String, val size: Long, val category: Category) {
    val file get() = File(path)
}

object Cleaner {
    private const val BIG = 100L * 1024 * 1024
    private val TEMP_EXT = setOf("tmp", "temp", "log", "bak", "old", "cache", "thumbdata")

    /** Devuelve (total, libre) en bytes del almacenamiento interno. */
    fun storage(): Pair<Long, Long> {
        val s = StatFs(Environment.getDataDirectory().path)
        return s.totalBytes to s.availableBytes
    }

    /** Recorre el almacenamiento compartido buscando archivos que se pueden limpiar. */
    fun scan(): List<Item> {
        val root = Environment.getExternalStorageDirectory()
        val out = mutableListOf<Item>()
        root.walkTopDown()
            .onEnter { dir ->
                // Android/data y Android/obb son de otras apps: no se tocan.
                !(dir.name == "Android" && dir.parentFile == root)
            }
            .filter { it.isFile }
            .forEach { f ->
                val ext = f.extension.lowercase()
                val cat = when {
                    f.path.contains("/.thumbnails/") || f.name.lowercase().contains("thumbdata") -> Category.MINIATURAS
                    ext in TEMP_EXT -> Category.TEMPORALES
                    ext == "apk" -> Category.APK
                    f.length() >= BIG -> Category.GRANDES
                    else -> null
                }
                if (cat != null) out += Item(f.path, f.length(), cat)
            }
        return out.sortedByDescending { it.size }
    }

    /** Borra los archivos indicados y devuelve los bytes liberados. */
    fun delete(items: List<Item>): Long {
        var freed = 0L
        for (it in items) {
            val size = it.size
            if (runCatching { it.file.delete() }.getOrDefault(false)) freed += size
        }
        return freed
    }

    /** Borra la caché propia de la app (la de otras apps solo se puede desde Ajustes). */
    fun clearOwnCache(context: Context): Long {
        var freed = 0L
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { dir ->
            dir.listFiles()?.forEach { f ->
                val size = if (f.isDirectory) f.walkTopDown().sumOf { x -> if (x.isFile) x.length() else 0L } else f.length()
                if (f.deleteRecursively()) freed += size
            }
        }
        return freed
    }
}
