package com.fablewave.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlin.random.Random

fun songUri(id: String): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLong())

data class Song(val id: String, val title: String, val artist: String, val genre: String)

fun loadSongs(c: Context): List<Song> {
    val cols = mutableListOf("_id", "title", "artist")
    if (Build.VERSION.SDK_INT >= 30) cols += "genre"
    val songs = mutableListOf<Song>()
    c.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(),
        "mime_type = ?", arrayOf("audio/mpeg"), "title"
    )?.use {
        while (it.moveToNext()) songs += Song(
            it.getString(0), it.getString(1) ?: "Без названия", it.getString(2) ?: "",
            if (cols.size > 3) it.getString(3) ?: "" else ""
        )
    }
    return songs
}

class Store(c: Context) {
    private val p = c.getSharedPreferences("fablewave", Context.MODE_PRIVATE)

    fun set(key: String): Set<String> = p.getStringSet(key, emptySet())!!.toSet()

    fun toggle(key: String, value: String) {
        val s = set(key)
        p.edit().putStringSet(key, if (value in s) s - value else s + value).apply()
    }

    fun playlists() = p.all.keys.filter { it.startsWith("pl_") }.sorted()
    fun create(name: String) = p.edit().putStringSet("pl_$name", emptySet()).apply()
    fun delete(key: String) = p.edit().remove(key).apply()

    fun score(id: String) = p.getInt("s_$id", 0)
    fun addScore(id: String, delta: Int) =
        p.edit().putInt("s_$id", (score(id) + delta).coerceIn(-20, 50)).apply()

    // Настроение: ручная отметка важнее, иначе угадываем по жанру
    fun mood(s: Song): String = p.getString("m_${s.id}", null) ?: run {
        val g = s.genre.lowercase()
        when {
            listOf("rock", "dance", "electro", "metal", "punk", "house", "hip").any { it in g } -> "energy"
            listOf("ambient", "classic", "chill", "jazz", "acoustic", "lo-fi").any { it in g } -> "calm"
            else -> ""
        }
    }
    fun setMood(id: String, mood: String) = p.edit().putString("m_$id", mood).apply()
}

fun wave(all: List<Song>, store: Store, mood: String): List<Song> {
    val pool = all.filter { mood == "all" || store.mood(it) == mood }.toMutableList()
    val likes = store.set("likes")
    val result = mutableListOf<Song>()
    while (pool.isNotEmpty() && result.size < 50) {
        val pick = if (Random.nextFloat() < 0.2f) pool.random() else {
            // чем больше очков, тем выше шанс
            val weights = pool.map {
                (store.score(it.id) + (if (it.id in likes) 5 else 0) + 4).coerceIn(1, 100)
            }
            var r = Random.nextInt(weights.sum())
            pool[weights.indexOfFirst { r -= it; r < 0 }]
        }
        result += pick
        pool.remove(pick)
    }
    return result
}
