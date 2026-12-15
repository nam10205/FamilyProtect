package com.example.familyprotect.core

import android.util.Log
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class EventQueue(private val file: File) {
    private val lock = fileLockFor(file)

    fun add(e: Event) {
        synchronized(lock) {
            val current = readEventsFile(file)
            writeEventsFile(file, current + e)
        }
    }

    fun peekAll(): List<Event> = synchronized(lock) {
        readEventsFile(file)
    }

    fun remove(id: String) {
        synchronized(lock) {
            val current = readEventsFile(file)
            val updated = current.filterNot { it.id == id }
            if (updated.size != current.size) {
                writeEventsFile(file, updated)
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            if (file.exists()) {
                writeEventsFile(file, emptyList())
            }
        }
    }

    private companion object {
        private val locks = ConcurrentHashMap<String, Any>()

        fun fileLockFor(file: File): Any {
            val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            return locks.computeIfAbsent(key) { Any() }
        }
    }
}

private val coreEventJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun readEventsFile(file: File): List<Event> {
    if (!file.exists() || file.length() == 0L) return emptyList()
    return runCatching {
        coreEventJson.decodeFromString<List<Event>>(file.readText())
    }.getOrDefault(emptyList())
}

internal fun writeEventsFile(file: File, events: List<Event>) {
    runCatching {
        file.parentFile?.mkdirs()
        val encoded = coreEventJson.encodeToString(events)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(encoded)
        if (!tmp.renameTo(file)) {
            file.writeText(encoded)
            tmp.delete()
        }
    }
}

internal fun logCoreWarn(tag: String, msg: String, tr: Throwable? = null) {
    try {
        if (tr != null) Log.w(tag, msg, tr) else Log.w(tag, msg)
    } catch (_: RuntimeException) {
        System.err.println("$tag: $msg")
    }
}
