package com.cysarnujon.baixar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Um item do histórico: link, nome do arquivo, data e onde salvou. */
data class ItemHistorico(
    val link: String,
    val nomeArquivo: String,
    val dataMillis: Long,
    val ondeSalvou: String,
    val uri: String?,
    val mimeType: String
)

/**
 * Histórico guardado no próprio aparelho (SharedPreferences).
 * Atualizar o app não apaga: a chave e o formato ficam estáveis.
 */
object Historico {

    private const val PREFS = "baixar_historico"
    private const val CHAVE = "itens"
    private const val MAX_ITENS = 200

    fun listar(context: Context): List<ItemHistorico> {
        val bruto = prefs(context).getString(CHAVE, null) ?: return emptyList()
        return try {
            val array = JSONArray(bruto)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                ItemHistorico(
                    link = o.optString("link"),
                    nomeArquivo = o.optString("nome"),
                    dataMillis = o.optLong("data"),
                    ondeSalvou = o.optString("onde"),
                    uri = o.optString("uri").ifBlank { null },
                    mimeType = o.optString("mime", "*/*")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun adicionar(context: Context, item: ItemHistorico) {
        val atuais = listar(context).toMutableList()
        atuais.removeAll { it.nomeArquivo == item.nomeArquivo && it.link == item.link }
        atuais.add(0, item)
        salvar(context, atuais.take(MAX_ITENS))
    }

    fun removerVarios(context: Context, itens: List<ItemHistorico>) {
        val chaves = itens.map { it.nomeArquivo to it.dataMillis }.toSet()
        salvar(context, listar(context).filterNot {
            (it.nomeArquivo to it.dataMillis) in chaves
        })
    }

    fun remover(context: Context, item: ItemHistorico) {
        salvar(context, listar(context).filterNot {
            it.nomeArquivo == item.nomeArquivo && it.dataMillis == item.dataMillis
        })
    }

    private fun salvar(context: Context, itens: List<ItemHistorico>) {
        val array = JSONArray()
        itens.forEach { item ->
            array.put(
                JSONObject()
                    .put("link", item.link)
                    .put("nome", item.nomeArquivo)
                    .put("data", item.dataMillis)
                    .put("onde", item.ondeSalvou)
                    .put("uri", item.uri ?: "")
                    .put("mime", item.mimeType)
            )
        }
        prefs(context).edit().putString(CHAVE, array.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
