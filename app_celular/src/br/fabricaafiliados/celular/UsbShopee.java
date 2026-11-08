package br.fabricaafiliados.celular;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;

/** Transporte ADB por USB ou Wi-Fi. Só o shell autorizado (permissão DUMP) entrega pedidos. */
final class UsbShopee extends BroadcastReceiver {
    private static final String PREFIXO = "br.fabricaafiliados.celular.USB_";
    private static final int PRONTO = 1, ESPERA = 2, RODANDO = 3, RASCUNHO = 4, CONFERIR = 5, ERRO = 6;
    private final FabricaAccessibilityService svc;
    private final SharedPreferences resultados;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final Runnable expirarConexao = () -> definirTransporte("");
    private String transporte = "";
    private volatile boolean reproduzindo, confirmado;

    UsbShopee(FabricaAccessibilityService svc) {
        this.svc = svc;
        resultados = svc.getSharedPreferences("shopee_usb", Context.MODE_PRIVATE);
        IntentFilter filtro = new IntentFilter();
        for (String acao : new String[]{"PRONTO", "STATUS", "INICIAR"}) filtro.addAction(PREFIXO + acao);
        if (Build.VERSION.SDK_INT >= 33)
            svc.registerReceiver(this, filtro, "android.permission.DUMP", null, Context.RECEIVER_EXPORTED);
        else
            svc.registerReceiver(this, filtro, "android.permission.DUMP", null);
    }

    void fechar() {
        principal.removeCallbacks(expirarConexao);
        svc.unregisterReceiver(this);
    }

    String transporte() {
        return transporte;
    }

    private void definirTransporte(String via) {
        if (!via.equals(transporte)) {
            transporte = via;
            Eventos.notificar();
        }
    }

    private void registrarConexao(String via) {
        if (!"USB".equals(via) && !"Wi-Fi".equals(via)) return;
        definirTransporte(via);
        principal.removeCallbacks(expirarConexao);
        principal.postDelayed(expirarConexao, 50_000);
    }

    void aoEvento(AccessibilityEvent evento) {
        if (!reproduzindo || !Plataforma.PACOTE_SHOPEE.contentEquals(evento.getPackageName() == null
                ? "" : evento.getPackageName()) || evento.getEventType() != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)
            return;
        for (CharSequence texto : evento.getText()) {
            String t = texto.toString().trim();
            if (t.equalsIgnoreCase("Rascunho salvo") || t.equalsIgnoreCase("Rascunho salvo com sucesso")
                    || t.toLowerCase().contains("publicado") || t.toLowerCase().contains("postado") || t.toLowerCase().contains("sucesso"))
                confirmado = true;
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String id = i.getStringExtra("id");
        if (!isOrderedBroadcast() || id == null || !id.matches("[a-f0-9]{32}")) return;
        String acao = i.getAction();
        if ((PREFIXO + "PRONTO").equals(acao)) registrarConexao(i.getStringExtra("transporte"));
        String anterior = resultados.getString(id, "");
        if ((PREFIXO + "STATUS").equals(acao)) {
            if (anterior.isEmpty()) responder(CONFERIR, "Pedido sem retorno no Android. Confira os rascunhos.");
            else devolver(anterior);
            return;
        }
        if ((PREFIXO + "INICIAR").equals(acao) && !anterior.isEmpty()) {
            devolver(anterior);
            return;
        }
        String espera = impedimento();
        if (espera != null) {
            responder(ESPERA, espera);
            return;
        }
        if ((PREFIXO + "PRONTO").equals(acao)) {
            responder(PRONTO, "Android pronto.");
            return;
        }
        if (!gravar(id, RODANDO, "Executando no Android.")) {
            responder(ESPERA, "Não consegui gravar o estado no Android.");
            return;
        }
        if (!svc.iniciarUsb(() -> executar(id))) {
            resultados.edit().remove(id).commit();
            responder(ESPERA, "Celular bloqueado ou ocupado.");
            return;
        }
        responder(RODANDO, "Pedido recebido.");
    }

    @SuppressWarnings("deprecation")
    private String impedimento() {
        if (Build.VERSION.SDK_INT < 30) return "O modo USB requer Android 11 ou superior.";
        if (!PostagemControle.telaLiberada(svc)) return "Mantenha a tela ligada e desbloqueada.";
        if (svc.gravando() || svc.postando()) return "O Serviço de Acessibilidade está ocupado.";
        try {
            String versao = svc.getPackageManager().getPackageInfo(Plataforma.PACOTE_SHOPEE, 0).versionName;
            if (!"3.85.37".equals(versao)) return "As telas da Shopee " + versao + " precisam ser mapeadas para o modo USB.";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "Instale a Shopee BR no celular.";
        }
        return null;
    }

    private void executar(String id) {
        File raiz = svc.getExternalMediaDirs()[0];
        File pasta = new File(raiz, id);
        File dados = new File(pasta, "pedido.json");
        File mp4 = new File(pasta, "video.mp4");
        boolean iniciou = false;
        try {
            JSONObject pedido;
            try (InputStream in = new FileInputStream(dados)) {
                pedido = lerJson(in);
            }
            if (!id.equals(pedido.getString("id")) || pedido.getLong("tamanho") <= 0
                    || mp4.length() != pedido.getLong("tamanho")) throw new IOException("Pedido USB incompleto.");
            VideoFila v = VideoFila.deJson(pedido);
            if (v.produto.trim().isEmpty() || v.legendaShopee.trim().isEmpty())
                throw new IOException("Produto ou legenda ausente no pedido USB.");
            Macro m;
            if (pedido.has("macro")) {
                m = Macro.deJson(pedido.getJSONObject("macro"));
            } else {
                try (InputStream in = svc.getAssets().open("shopee_usb.json")) {
                    m = Macro.deJson(lerJson(in));
                }
            }
            m.calibracaoUsb = pedido.optJSONObject("calibracao");
            if (m.vazia() || !Plataforma.SHOPEE.equals(m.plataforma))
                throw new IOException("Macro USB da Shopee inválida.");
            Galeria.Item item;
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream in = new DigestInputStream(new FileInputStream(mp4), sha)) {
                item = Galeria.importarUsb(svc, id, in, v.tamanho);
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : sha.digest()) hash.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
            if (!pedido.getString("sha256").contentEquals(hash)) {
                Galeria.apagar(svc, item);
                throw new IOException("O MP4 recebido diverge do vídeo aprovado.");
            }
            if (!Galeria.isolarUsb(svc, id, item))
                throw new IOException("Não consegui isolar o MP4 aprovado no álbum FabricaUSB.");
            confirmado = false;
            iniciou = true;
            MacroPlayer.Resultado r = svc.executarUsb(m, v.variaveis(Plataforma.SHOPEE),
                    (numero, total, passo) -> reproduzindo = numero == total);
            if (!r.ok) gravar(id, reproduzindo ? CONFERIR : ERRO, r.mensagem);
            else if (confirmado) {
                String msg = "publicado".equals(m.resultado) ? "A Shopee confirmou que o vídeo foi publicado." : "A Shopee confirmou que o rascunho foi salvo.";
                gravar(id, RASCUNHO, msg);
            } else {
                String msg = "publicado".equals(m.resultado) ? "Toque em Publicar executado. Confira se o vídeo apareceu no seu perfil." : "Toque em Rascunhos executado. Confira se o vídeo apareceu no celular.";
                gravar(id, CONFERIR, msg);
            }
        } catch (Exception e) {
            gravar(id, iniciou ? CONFERIR : ERRO, e.getMessage());
            Log.w("FabricaUSB", "Falha no pedido USB", e);
        } finally {
            reproduzindo = false;
            Galeria.mostrarTodos(svc);
            dados.delete();
            mp4.delete();
            pasta.delete();
        }
    }

    private static JSONObject lerJson(InputStream in) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            bytes.write(buf, 0, n);
            if (bytes.size() > 65536) throw new IOException("JSON USB excedeu o limite.");
        }
        return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
    }

    private boolean gravar(String id, int codigo, String mensagem) {
        return resultados.edit().putString(id, codigo + ":" + (mensagem == null ? "Falha no Android." : mensagem)).commit();
    }

    private void devolver(String valor) {
        responder(valor.charAt(0) - '0', valor.substring(2));
    }

    private void responder(int codigo, String mensagem) {
        setResultCode(codigo);
        setResultData(mensagem);
    }
}
