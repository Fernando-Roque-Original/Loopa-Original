package br.fabricaafiliados.autonomo

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class Segredos(context: Context) {
    private val prefs = context.getSharedPreferences("credenciais_cifradas", Context.MODE_PRIVATE)
    private val aliasKeystore = "fabrica-autonoma-credenciais-v1"

    private fun chave(): SecretKey = synchronized(LOCK) {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(aliasKeystore, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(KeyGenParameterSpec.Builder(aliasKeystore, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build())
            }.generateKey()
    }

    fun salvar(token: String): String {
        val id = UUID.randomUUID().toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, chave())
            updateAAD(id.toByteArray())
        }
        val blob = cipher.iv + cipher.doFinal(token.toByteArray())
        check(prefs.edit().putString(id, Base64.encodeToString(blob, Base64.NO_WRAP)).commit())
        return id
    }

    fun ler(id: String): String {
        val blob = prefs.getString(id, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
            ?: error("Configure a chave da IA.")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, chave(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
            updateAAD(id.toByteArray())
        }
        return cipher.doFinal(blob, 12, blob.size - 12).decodeToString()
    }

    fun remover(id: String) {
        if (id.isNotEmpty()) prefs.edit().remove(id).apply()
    }

    private companion object { val LOCK = Any() }
}
