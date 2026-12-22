package app.pulse.core

import java.io.File
import java.io.FileOutputStream

/**
 * Write-then-rename: a failed or interrupted write (disk full, process killed) leaves the previous file whole
 * instead of a truncated one. On Android the rename replaces the old file in one step; [replace] is a parameter
 * only so tests can run on systems where [File.renameTo] won't overwrite. Throws when the write fails.
 */
fun File.writeTextAtomically(text: String, replace: (File, File) -> Boolean = { from, to -> from.renameTo(to) }) {
    val tmp = File(parentFile, "$name.tmp")
    FileOutputStream(tmp).use { it.write(text.toByteArray()); it.fd.sync() }
    check(replace(tmp, this)) { "could not replace $name" }
}

/**
 * Parses this file; null when it doesn't exist or can't be read. An unreadable file is moved aside to
 * "name.bad" (then .bad1, .bad2…) so the next save can't overwrite what may still be recovered from it.
 */
fun <T : Any> File.readOrSetAside(onUnreadable: (Throwable, File) -> Unit = { _, _ -> }, parse: (String) -> T): T? {
    if (!exists()) return null
    return runCatching { parse(readText()) }.getOrElse { e ->
        var aside = File(parentFile, "$name.bad")
        var n = 1
        while (aside.exists()) aside = File(parentFile, "$name.bad${n++}")
        if (!renameTo(aside)) runCatching { copyTo(aside) }
        onUnreadable(e, aside)
        null
    }
}
