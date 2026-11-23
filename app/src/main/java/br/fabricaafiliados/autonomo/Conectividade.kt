package br.fabricaafiliados.autonomo

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal object Conectividade {
    fun online(c: Context): Boolean {
        val rede = c.getSystemService(ConnectivityManager::class.java) ?: return false
        val capacidades = rede.getNetworkCapabilities(rede.activeNetwork) ?: return false
        return capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
