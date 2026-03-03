import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest
import kotlin.system.measureTimeMillis
import kotlin.time.Duration.Companion.seconds

suspend fun calculateSha256(file: File): String = withContext(Dispatchers.IO) {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        var bytesRead: Int
        while (input.read(buffer).also { bytesRead = it } != -1) {
            md.update(buffer, 0, bytesRead)
        }
    }
    md.digest().joinToString("") { "%02x".format(it) }
}

suspend fun findJsonFiles(dir: File): List<File> = withContext(Dispatchers.IO) {
    dir.walkTopDown()
        .filter { it.isFile && it.extension.equals("json", ignoreCase = true) }
        .toList()
}

fun main() = runBlocking {
    val directoryPath = "/Users/egorzulev/test-duplicates"  // ← поменяй здесь
    val timeoutSeconds = 12L                   // ← можно менять

    val rootDir = File(directoryPath)
    if (!rootDir.isDirectory) {
        println("Ошибка: ${rootDir.absolutePath} — не является директорией")
        return@runBlocking
    }

    val totalTime = measureTimeMillis {
        val result = withTimeoutOrNull(timeoutSeconds.seconds) {
            val jsonFiles = findJsonFiles(rootDir)
            println("Найдено JSON-файлов: ${jsonFiles.size}")

            val hashToFiles = mutableMapOf<String, MutableList<String>>()

            coroutineScope {
                jsonFiles.map { file ->
                    async {
                        try {
                            val hash = calculateSha256(file)
                            synchronized(hashToFiles) {
                                hashToFiles.computeIfAbsent(hash) { mutableListOf() }
                                    .add(file.absolutePath)
                            }
                        } catch (e: Exception) {
                            println("Ошибка при обработке ${file.name}: ${e.message}")
                        }
                    }
                }.awaitAll()   // ждём завершения всех хеш-расчётов
            }

            // Фильтруем только дубликаты (группы ≥ 2 файлов)
            val duplicates = hashToFiles.filter { it.value.size >= 2 }

            if (duplicates.isEmpty()) {
                println("Дубликатов не найдено.")
            } else {
                println("\nНайдены дубликаты:")
                duplicates.forEach { (hash, paths) ->
                    println("SHA-256: $hash")
                    paths.forEach { println("  • $it") }
                    println()
                }
            }
        }

        if (result == null) {
            println("\nПоиск прерван по таймауту ($timeoutSeconds секунд)")
        }
    }

    println("Общее время: ${totalTime / 1000.0} сек")
}