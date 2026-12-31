package io.github.marioleonardo.utilitymario

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

private const val BASE =
    "https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models"

/** Modelli su disco. Gli hash sono dei file già scompattati. */
class ModelStore(private val dir: File) {
    private class Model(val name: String, val sha256: String)

    private val models = listOf(
        Model("en-es-it-pt.tzf", "93d31b5893148bc52012611ad0075fd84d1b51eee5b32bac8fca39fa1c8afdf3"),
        Model("silero_vad.onnx", "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31"),
    )

    val asr get() = File(dir, models[0].name)
    val vad get() = File(dir, models[1].name)
    val installed get() = models.all { File(dir, it.name).exists() }

    fun download() {
        dir.mkdirs()
        models.filterNot { File(dir, it.name).exists() }.forEach(::download)
    }

    fun delete() {
        dir.deleteRecursively()
    }

    private fun download(model: Model) {
        val part = File(dir, "${model.name}.part")
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = URL("$BASE/${model.name}.gz").openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            DigestInputStream(GZIPInputStream(connection.inputStream), digest).use { input ->
                part.outputStream().use(input::copyTo)
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            check(hash == model.sha256) { "Hash errato per ${model.name}" }
            check(part.renameTo(File(dir, model.name))) { "Impossibile salvare ${model.name}" }
        } finally {
            part.delete()
            connection.disconnect()
        }
    }
}
