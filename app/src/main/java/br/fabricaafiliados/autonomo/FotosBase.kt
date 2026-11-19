package br.fabricaafiliados.autonomo

import android.content.Context
import java.io.File

/**
 * Guarda as fotografias que passaram na triagem UGC.
 *
 * A pasta de producao vive em cacheDir e e apagada ao fim do trabalho. Como a
 * conferencia acontece depois, os arquivos precisam de um destino estavel:
 * `filesDir/videos/<postagemId>/`. So o operador apaga.
 *
 * A serializacao usa JSON simples escrito a mao, e nao `org.json`, para poder
 * ser verificada por teste unitario na JVM. Perder esta lista significaria
 * perder a base de comparacao da conferencia, entao ela precisa de cobertura.
 *
 * O registro guarda as aprovadas na triagem e quais foram usadas na
 * renderizacao. Reprovar permite trocar a base entre as aprovadas sem refazer a
 * extracao do anuncio.
 */
internal object FotosBase {

    data class Conjunto(val aprovadas: List<String>, val usadas: List<String>) {
        fun toJson(): String = buildString {
            append("{\"aprovadas\":").append(escaparLista(aprovadas))
            append(",\"usadas\":").append(escaparLista(usadas)).append('}')
        }

        companion object {
            fun de(json: String?): Conjunto {
                if (json.isNullOrBlank()) return Conjunto(emptyList(), emptyList())
                return try {
                    Conjunto(lerLista(json, "aprovadas"), lerLista(json, "usadas"))
                } catch (_: Exception) {
                    Conjunto(emptyList(), emptyList())
                }
            }

            private fun escaparLista(valores: List<String>): String =
                valores.joinToString(prefix = "[", postfix = "]") { escapar(it) }

            private fun escapar(valor: String): String = buildString {
                append('"')
                for (ch in valor) when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
                }
                append('"')
            }

            private fun lerLista(json: String, chave: String): List<String> {
                val marca = "\"$chave\":["
                val inicio = json.indexOf(marca)
                if (inicio < 0) return emptyList()
                val fim = json.indexOf(']', inicio + marca.length)
                if (fim < 0) return emptyList()
                val corpo = json.substring(inicio + marca.length, fim)
                val itens = mutableListOf<String>()
                var i = 0
                while (i < corpo.length) {
                    if (corpo[i] != '"') { i++; continue }
                    val sb = StringBuilder()
                    i++
                    while (i < corpo.length && corpo[i] != '"') {
                        if (corpo[i] == '\\' && i + 1 < corpo.length) {
                            i++
                            when (corpo[i]) {
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'u' -> {
                                    sb.append(corpo.substring(i + 1, i + 5).toInt(16).toChar())
                                    i += 4
                                }
                                else -> sb.append(corpo[i])
                            }
                        } else sb.append(corpo[i])
                        i++
                    }
                    itens += sb.toString()
                    i++
                }
                return itens
            }
        }
    }

    fun pasta(c: Context, postagemId: Long): File =
        File(c.filesDir, "videos/$postagemId").apply { mkdirs() }

    /** Grava os bytes aprovados e devolve os caminhos absolutos, na ordem recebida. */
    fun salvar(c: Context, postagemId: Long, imagens: List<Pair<ByteArray, String>>): List<String> {
        val destino = pasta(c, postagemId)
        return imagens.mapIndexed { i, (bytes, mime) ->
            val ext = when (mime) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> error("Formato de imagem nao suportado na base: $mime")
            }
            File(destino, "base-$i.$ext").apply { writeBytes(bytes) }.absolutePath
        }
    }

    fun existe(caminho: String?): Boolean = !caminho.isNullOrBlank() && File(caminho).isFile

    /** Apaga a pasta da postagem. Usado no descarte definitivo e na regeneracao. */
    fun limpar(c: Context, postagemId: Long) {
        pasta(c, postagemId).deleteRecursively()
    }
}
