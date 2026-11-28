package br.fabricaafiliados.autonomo

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.WindowInsetsController

/**
 * Gerenciador de aparência (Claro / Escuro / Sistema) da Loopa.
 *
 * Mantém a paleta ativa sincronizada com a preferência salva e com o tema
 * do sistema operacional, fornecendo cores em ARGB puro (testáveis fora do Android).
 */
enum class ModoTema(val id: String, val rotulo: String, val emoji: String) {
    SISTEMA("sistema", "Sistema", "📱"),
    CLARO("claro", "Claro", "☀️"),
    ESCURO("escuro", "Escuro", "🌙");

    companion object {
        fun deId(id: String?): ModoTema = entries.firstOrNull { it.id == id } ?: SISTEMA
    }
}

data class PaletaTema(
    val escuro: Boolean,
    // Superfícies
    val fundo: Int,
    val card: Int,
    val subcard: Int,
    val borda: Int,
    val bordaCard: Int,
    val divisor: Int,
    // Acento Shopee
    val shopee: Int,
    val shopeePress: Int,
    val shopeeClaro: Int,
    val bordaShopee: Int,
    val cabecalhoTopo: Int,
    val cabecalhoBase: Int,
    val shopeeDesabilitado: Int,
    // Textos e ícones
    val textoTitulo: Int,
    val textoPadrao: Int,
    val textoMuted: Int,
    val hint: Int,
    val desabilitado: Int,
    val seta: Int,
    // Switch
    val thumbOff: Int,
    val trackOn: Int,
    val trackOff: Int,
    // Status / badges
    val emeraldTexto: Int,
    val emeraldFundo: Int,
    val amberTexto: Int,
    val amberFundo: Int,
    val azulTexto: Int,
    val azulFundo: Int,
    val roxoTexto: Int,
    val roxoFundo: Int,
    val erroTexto: Int,
    val erroFundo: Int,
)

object TemaApp {
    private const val PREFS = "tema_app"
    private const val CHAVE_MODO = "modo"

    val PALETA_CLARA = PaletaTema(
        escuro = false,
        fundo = 0xFFF5F5F5.toInt(),
        card = 0xFFFFFFFF.toInt(),
        subcard = 0xFFFAFAFA.toInt(),
        borda = 0xFFE5E5E5.toInt(),
        bordaCard = 0xFFECECEC.toInt(),
        divisor = 0xFFEFEFEF.toInt(),
        shopee = 0xFFEE4D2D.toInt(),
        shopeePress = 0xFFD73211.toInt(),
        shopeeClaro = 0xFFFFF1EC.toInt(),
        bordaShopee = 0xFFFAD3C7.toInt(),
        cabecalhoTopo = 0xFFF05330.toInt(),
        cabecalhoBase = 0xFFD2371A.toInt(),
        shopeeDesabilitado = 0xFFF4AE9F.toInt(),
        textoTitulo = 0xFF222222.toInt(),
        textoPadrao = 0xFF3A3A3A.toInt(),
        textoMuted = 0xFF6B6B6B.toInt(),
        hint = 0xFF8A8A8A.toInt(),
        desabilitado = 0xFFA8A8A8.toInt(),
        seta = 0xFFA6A6A6.toInt(),
        thumbOff = 0xFFFAFAFA.toInt(),
        trackOn = 0xFFF7A48F.toInt(),
        trackOff = 0xFFC9C9C9.toInt(),
        emeraldTexto = 0xFF00796B.toInt(),
        emeraldFundo = 0xFFE0F4F1.toInt(),
        amberTexto = 0xFF8A4B00.toInt(),
        amberFundo = 0xFFFFF1DC.toInt(),
        azulTexto = 0xFF1D5BBF.toInt(),
        azulFundo = 0xFFE7F0FD.toInt(),
        roxoTexto = 0xFF6A3BA8.toInt(),
        roxoFundo = 0xFFF1EAFB.toInt(),
        erroTexto = 0xFFB42318.toInt(),
        erroFundo = 0xFFFDECEA.toInt(),
    )

    val PALETA_ESCURA = PaletaTema(
        escuro = true,
        fundo = 0xFF0F1115.toInt(),
        card = 0xFF1A1D24.toInt(),
        subcard = 0xFF232732.toInt(),
        borda = 0xFF2E3340.toInt(),
        bordaCard = 0xFF2E3340.toInt(),
        divisor = 0xFF262B36.toInt(),
        shopee = 0xFFEE4D2D.toInt(),
        shopeePress = 0xFFFF7A5C.toInt(),
        shopeeClaro = 0xFF2B1A17.toInt(),
        bordaShopee = 0xFF5C2D22.toInt(),
        cabecalhoTopo = 0xFFC83A1D.toInt(),
        cabecalhoBase = 0xFF9E2B14.toInt(),
        shopeeDesabilitado = 0xFF6E352A.toInt(),
        textoTitulo = 0xFFF3F4F6.toInt(),
        textoPadrao = 0xFFD1D5DB.toInt(),
        textoMuted = 0xFF9CA3AF.toInt(),
        hint = 0xFF7B8291.toInt(),
        desabilitado = 0xFF646B7A.toInt(),
        seta = 0xFF7B8291.toInt(),
        thumbOff = 0xFFD1D5DB.toInt(),
        trackOn = 0xFF993622.toInt(),
        trackOff = 0xFF3A4050.toInt(),
        emeraldTexto = 0xFF34D399.toInt(),
        emeraldFundo = 0xFF122B24.toInt(),
        amberTexto = 0xFFFBBF24.toInt(),
        amberFundo = 0xFF2E2412.toInt(),
        azulTexto = 0xFF60A5FA.toInt(),
        azulFundo = 0xFF16243B.toInt(),
        roxoTexto = 0xFFC084FC.toInt(),
        roxoFundo = 0xFF251A36.toInt(),
        erroTexto = 0xFFF87171.toInt(),
        erroFundo = 0xFF33181B.toInt(),
    )

    @Volatile
    var escuroAtivo: Boolean = false
        private set

    val atual: PaletaTema
        get() = paleta(escuroAtivo)

    fun paleta(escuro: Boolean): PaletaTema = if (escuro) PALETA_ESCURA else PALETA_CLARA

    fun resolverEscuro(modo: ModoTema, sistemaEscuro: Boolean): Boolean = when (modo) {
        ModoTema.CLARO -> false
        ModoTema.ESCURO -> true
        ModoTema.SISTEMA -> sistemaEscuro
    }

    fun proximoModo(atual: ModoTema): ModoTema = when (atual) {
        ModoTema.SISTEMA -> ModoTema.ESCURO
        ModoTema.ESCURO -> ModoTema.CLARO
        ModoTema.CLARO -> ModoTema.SISTEMA
    }

    fun sistemaEmModoEscuro(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun modo(context: Context): ModoTema {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ModoTema.deId(prefs.getString(CHAVE_MODO, ModoTema.SISTEMA.id))
    }

    fun definirModo(context: Context, modo: ModoTema) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(CHAVE_MODO, modo.id)
            .apply()
        escuroAtivo = resolverEscuro(modo, sistemaEmModoEscuro(context))
    }

    fun estaEscuro(context: Context): Boolean =
        resolverEscuro(modo(context), sistemaEmModoEscuro(context))

    /** Aplica o tema Android e atualiza a paleta ativa; deve ser chamado antes de super.onCreate. */
    fun aplicar(activity: Activity): Boolean {
        val escuro = estaEscuro(activity)
        escuroAtivo = escuro
        activity.setTheme(if (escuro) R.style.Tema_Loopa_Escuro else R.style.Tema_Loopa)
        return escuro
    }

    /**
     * Aplica cores de statusBar e navigationBar compatíveis com o tema atual.
     *
     * Seguro dentro de `onCreate`: enquanto o DecorView ainda não foi anexado,
     * `window.insetsController` lança NullPointerException no Android 11+.
     * Por isso toda a estilização roda em try/catch e pode ser repetida depois.
     */
    @Suppress("DEPRECATION")
    fun estilizarBarrasSistema(activity: Activity) {
        val p = atual
        val w = activity.window ?: return
        runCatching {
            w.statusBarColor = p.cabecalhoTopo
            w.navigationBarColor = p.card
        }
        val decor = runCatching { w.decorView }.getOrNull()
        if (decor == null) {
            // Janela ainda não montada: reaplica quando o DecorView estiver disponível.
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                runCatching { estilizarBarrasSistema(activity) }
            }
            return
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val ctrl = w.insetsController ?: return@runCatching
                val flagNav = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                ctrl.setSystemBarsAppearance(if (p.escuro) 0 else flagNav, flagNav)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val atualFlags = decor.systemUiVisibility
                decor.systemUiVisibility = if (p.escuro) {
                    atualFlags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
                } else {
                    atualFlags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
            }
        }
    }

    fun deveRecriar(context: Context, escuroAplicado: Boolean): Boolean =
        estaEscuro(context) != escuroAplicado

    @Suppress("DEPRECATION")
    fun recriarSuave(activity: Activity) {
        activity.recreate()
        activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
