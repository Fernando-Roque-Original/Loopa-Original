package br.fabricaafiliados.celular;

import android.content.Context;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Diagnóstico: guarda em Android/data/br.fabricaafiliados.celular/files/diagnostico/ o "mapa" das telas
 * da Shopee/TikTok vistas durante o Aprender e no ponto em que uma repetição falhou, e uma cópia da macro.
 * Serve para corrigir macros pelo PC (via cabo). Só guarda telas dos apps da rede (nunca de outros apps)
 * e nunca o conteúdo de campos de senha.
 */
final class Diagnostico {
    private Diagnostico() {}

    private static final int MAX_ARQUIVOS = 80;
    private static int ultimoHash;
    private static long ultimoEm;
    private static int contador;

    static File pasta(Context c) {
        File base = c.getExternalFilesDir("diagnostico");
        if (base == null) base = new File(c.getFilesDir(), "diagnostico");
        //noinspection ResultOfMethodCallIgnored
        base.mkdirs();
        return base;
    }

    static synchronized void limparTelas(Context c) {
        File[] fs = pasta(c).listFiles();
        if (fs != null) for (File f : fs) if (f.getName().startsWith("tela_")) //noinspection ResultOfMethodCallIgnored
            f.delete();
        contador = 0;
        ultimoHash = 0;
    }

    /** Salva a árvore da tela (só se mudou). motivo vai no nome do arquivo. */
    static synchronized void salvarTela(Context c, AccessibilityNodeInfo raiz, String motivo, boolean forcar) {
        if (raiz == null) return;
        long agora = System.currentTimeMillis();
        if (!forcar && agora - ultimoEm < 600) return;
        StringBuilder sb = new StringBuilder();
        escrever(raiz, 0, sb, new int[]{0});
        int h = sb.toString().hashCode();
        if (!forcar && h == ultimoHash) return;
        ultimoHash = h;
        ultimoEm = agora;
        contador++;
        String nome = String.format(Locale.ROOT, "tela_%03d_%s_%s.txt", contador, motivo,
                new SimpleDateFormat("HHmmss", Locale.ROOT).format(new Date(agora)));
        gravar(new File(pasta(c), nome), "pacote: " + raiz.getPackageName() + "\n" + sb);
        podar(c);
    }

    private static void escrever(AccessibilityNodeInfo n, int prof, StringBuilder sb, int[] total) {
        if (n == null || prof > 45 || total[0] > 1500) return;
        total[0]++;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        for (int i = 0; i < prof; i++) sb.append(' ');
        String cl = MacroRecorder.s(n.getClassName());
        sb.append(cl.substring(cl.lastIndexOf('.') + 1));
        String id = MacroRecorder.s(n.getViewIdResourceName());
        if (!id.isEmpty()) sb.append(" id=").append(id);
        String t = n.isPassword() ? "***" : MacroRecorder.s(n.getText());
        if (!t.isEmpty()) sb.append(" t=\"").append(t.replace('\n', ' ')).append('"');
        String d = MacroRecorder.s(n.getContentDescription());
        if (!d.isEmpty()) sb.append(" d=\"").append(d.replace('\n', ' ')).append('"');
        String dica = MacroRecorder.s(n.getHintText());
        if (!dica.isEmpty()) sb.append(" dica=\"").append(dica).append('"');
        sb.append(' ').append(r.toShortString());
        if (n.isClickable()) sb.append(" CLICK");
        if (n.isEditable()) sb.append(" EDIT");
        if (n.isCheckable()) sb.append(n.isChecked() ? " ON" : " OFF");
        if (n.isScrollable()) sb.append(" SCROLL");
        if (!n.isVisibleToUser()) sb.append(" invisivel");
        sb.append('\n');
        for (int i = 0; i < n.getChildCount(); i++) escrever(n.getChild(i), prof + 1, sb, total);
    }

    static void salvarMacro(Context c, Macro m) {
        try {
            gravar(new File(pasta(c), Macro.arquivo(m.plataforma)), m.paraJson().toString(2));
        } catch (JSONException ignored) {
        }
    }

    static void salvarTexto(Context c, String nome, String texto) {
        gravar(new File(pasta(c), nome), texto);
    }

    private static void gravar(File f, String texto) {
        try (OutputStream os = new FileOutputStream(f)) {
            os.write(texto.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static void podar(Context c) {
        File[] fs = pasta(c).listFiles((dir, name) -> name.startsWith("tela_"));
        if (fs == null || fs.length <= MAX_ARQUIVOS) return;
        Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - MAX_ARQUIVOS; i++) //noinspection ResultOfMethodCallIgnored
            fs[i].delete();
    }
}
