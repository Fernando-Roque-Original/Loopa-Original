package br.fabricaafiliados.autonomo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class ShopeeShareReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.i("ShopeeShare", "=== INICIANDO PROCESSAMENTO (BROADCAST) ===")
        val textoBruto = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        Log.i("ShopeeShare", "Texto recebido: $textoBruto")
        // Apenas log por enquanto - não faz nada
    }
}