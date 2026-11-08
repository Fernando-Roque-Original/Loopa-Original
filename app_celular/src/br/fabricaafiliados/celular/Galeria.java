package br.fabricaafiliados.celular;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;

/** Salva os vídeos na galeria (Movies/FabricaAfiliados) para a Shopee e o TikTok conseguirem escolhê-los. */
final class Galeria {
    private Galeria() {}

    static final String SUBPASTA = "FabricaAfiliados";
    static final String ALBUM_USB = "FabricaUSB";
    static final String PASTA_REL_USB = Environment.DIRECTORY_MOVIES + "/" + ALBUM_USB;
    static final String PASTA_REL = Environment.DIRECTORY_MOVIES + "/" + SUBPASTA;

    static final class Item {
        final Uri uri;
        final long tamanho;

        Item(Uri uri, long tamanho) {
            this.uri = uri;
            this.tamanho = tamanho;
        }
    }

    static String nomeArquivo(String id) {
        return id.replaceAll("[^A-Za-z0-9._-]", "_") + ".mp4";
    }

    private static Uri colecao() {
        return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    }

    @SuppressWarnings("deprecation")
    private static File arquivoLegado(String nome) {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), SUBPASTA);
        return new File(dir, nome);
    }

    /** Procura o vídeo já salvo por este app. Retorna null se não existir. */
    static Item localizar(Context c, String id) {
        String nome = nomeArquivo(id);
        if (Build.VERSION.SDK_INT >= 29) {
            String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE};
            String sel = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            try (Cursor cur = c.getContentResolver().query(colecao(), proj, sel,
                    new String[]{nome, PASTA_REL + "%"}, MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
                if (cur != null && cur.moveToFirst())
                    return new Item(ContentUris.withAppendedId(colecao(), cur.getLong(0)), cur.getLong(1));
            } catch (RuntimeException ignored) {
            }
            return null;
        }
        File f = arquivoLegado(nome);
        return f.isFile() ? new Item(Uri.fromFile(f), f.length()) : null;
    }

    static void apagar(Context c, Item it) {
        if (it == null) return;
        try {
            if ("file".equals(it.uri.getScheme())) {
                String p = it.uri.getPath();
                if (p != null && new File(p).delete())
                    MediaScannerConnection.scanFile(c, new String[]{p}, null, null);
            } else {
                c.getContentResolver().delete(it.uri, null, null);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static long copiar(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
            total += n;
        }
        out.flush();
        return total;
    }

    /** Baixa o vídeo da Central em streaming direto para a galeria. */
    static Item baixar(Context c, VideoFila v) throws IOException {
        HttpURLConnection con = CentralApi.abrirDownload(c, v.caminhoVideo());
        try {
            long esperado = con.getContentLengthLong();
            if (esperado < 0) esperado = v.tamanho;
            try (InputStream in = new BufferedInputStream(con.getInputStream())) {
                return gravar(c, nomeArquivo(v.id), in, esperado);
            }
        } finally {
            con.disconnect();
        }
    }

    private static Item gravar(Context c, String nome, InputStream in, long esperado) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) return gravarMediaStore(c, nome, in, esperado, PASTA_REL);
        return gravarLegado(c, nome, in, esperado);
    }

    static Item importarUsb(Context c, String id, InputStream in, long tamanho) throws IOException {
        return gravarMediaStore(c, nomeArquivo(id), in, tamanho, PASTA_REL_USB);
    }

    private static Item gravarMediaStore(Context c, String nome, InputStream in, long esperado, String pasta) throws IOException {
        ContentResolver cr = c.getContentResolver();
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, nome);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, pasta);
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        cv.put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis());
        Uri uri;
        try {
            uri = cr.insert(colecao(), cv);
        } catch (RuntimeException e) {
            throw new IOException("Não foi possível criar o vídeo na galeria: " + e.getMessage(), e);
        }
        if (uri == null) throw new IOException("Não foi possível criar o vídeo na galeria.");
        try {
            long n;
            try (OutputStream os = cr.openOutputStream(uri, "w")) {
                if (os == null) throw new IOException("Não foi possível abrir o arquivo na galeria.");
                n = copiar(in, os);
            }
            if (esperado > 0 && n != esperado)
                throw new IOException("Download incompleto (" + n + " de " + esperado + " bytes).");
            ContentValues fim = new ContentValues();
            fim.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, fim, null, null);
            return new Item(uri, n);
        } catch (IOException | RuntimeException e) {
            try {
                cr.delete(uri, null, null);
            } catch (RuntimeException ignored) {
            }
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Erro ao salvar o vídeo: " + e.getMessage(), e);
        }
    }

    private static Item gravarLegado(Context c, String nome, InputStream in, long esperado) throws IOException {
        File destino = arquivoLegado(nome);
        File dir = destino.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs())
            throw new IOException("Sem permissão para gravar na pasta Filmes. Conceda a permissão de armazenamento.");
        File parte = new File(dir, nome + ".part");
        long n;
        try (OutputStream os = new FileOutputStream(parte)) {
            n = copiar(in, os);
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            parte.delete();
            throw e;
        }
        if (esperado > 0 && n != esperado) {
            //noinspection ResultOfMethodCallIgnored
            parte.delete();
            throw new IOException("Download incompleto (" + n + " de " + esperado + " bytes).");
        }
        //noinspection ResultOfMethodCallIgnored
        destino.delete();
        if (!parte.renameTo(destino)) throw new IOException("Não foi possível finalizar o arquivo do vídeo.");
        MediaScannerConnection.scanFile(c, new String[]{destino.getAbsolutePath()}, new String[]{"video/mp4"}, null);
        return new Item(Uri.fromFile(destino), n);
    }

    /**
     * Durante a postagem, deixa SÓ o vídeo da vez visível no álbum FabricaAfiliados: os outros vídeos
     * da Fábrica ficam "pendentes" (invisíveis para a Shopee/TikTok) até {@link #mostrarTodos}.
     * Só mexe em arquivos criados por este app. Android 11+ (abaixo disso não faz nada).
     */
    static int ocultarOutros(Context c, String idAtual) {
        if (Build.VERSION.SDK_INT < 30) return 0;
        return ocultarOutros(c, idAtual, PASTA_REL);
    }

    private static int ocultarOutros(Context c, String idAtual, String pasta) {
        mostrarTodos(c); // nunca acumula
        String atual = nomeArquivo(idAtual);
        java.util.Set<String> ocultos = new java.util.HashSet<>();
        ContentResolver cr = c.getContentResolver();
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME};
        String sel = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=?";
        try (Cursor cur = cr.query(colecao(), proj, sel, new String[]{pasta + "/", c.getPackageName()}, null)) {
            while (cur != null && cur.moveToNext()) {
                if (atual.equals(cur.getString(1))) continue;
                Uri u = ContentUris.withAppendedId(colecao(), cur.getLong(0));
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
                try {
                    if (cr.update(u, cv, null, null) > 0) ocultos.add(u.toString());
                } catch (RuntimeException ignored) {
                }
            }
        } catch (RuntimeException ignored) {
        }
        Prefs.definirOcultosGaleria(c, ocultos);
        return ocultos.size();
    }

    static boolean isolarUsb(Context c, String id, Item atual) {
        ocultarOutros(c, id, PASTA_REL_USB);
        String[] colunas = {MediaStore.MediaColumns._ID};
        String filtro = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.IS_PENDING + "=0";
        try (Cursor cur = c.getContentResolver().query(colecao(), colunas, filtro,
                new String[]{PASTA_REL_USB + "/"}, null)) {
            return cur != null && cur.moveToFirst() && cur.getLong(0) == ContentUris.parseId(atual.uri)
                    && !cur.moveToNext();
        }
    }

    /** Volta a mostrar os vídeos escondidos por {@link #ocultarOutros} (chamado no fim de cada postagem e na sincronização). */
    static void mostrarTodos(Context c) {
        java.util.Set<String> ocultos = Prefs.ocultosGaleria(c);
        if (ocultos.isEmpty()) return;
        ContentResolver cr = c.getContentResolver();
        for (String s : ocultos) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                cr.update(Uri.parse(s), cv, null, null);
            } catch (RuntimeException ignored) {
            }
        }
        Prefs.definirOcultosGaleria(c, new java.util.HashSet<>());
    }

    /**
     * Recria o vídeo na galeria para que ele seja o MAIS RECENTE — assim a macro, que toca na
     * primeira miniatura da galeria do app, escolhe o vídeo certo.
     */
    static Item tornarMaisRecente(Context c, String id) throws IOException {
        Item it = localizar(c, id);
        if (it == null) throw new IOException("Vídeo não encontrado na galeria do celular.");
        String nome = nomeArquivo(id);
        if (Build.VERSION.SDK_INT < 29) {
            String p = it.uri.getPath();
            if (p != null) {
                File f = new File(p);
                //noinspection ResultOfMethodCallIgnored
                f.setLastModified(System.currentTimeMillis());
                MediaScannerConnection.scanFile(c, new String[]{p}, new String[]{"video/mp4"}, null);
            }
            return it;
        }
        ContentResolver cr = c.getContentResolver();
        File tmp = new File(c.getCacheDir(), "recente_" + nome);
        try {
            try (InputStream in = cr.openInputStream(it.uri); OutputStream os = new FileOutputStream(tmp)) {
                if (in == null) throw new IOException("Não foi possível ler o vídeo da galeria.");
                copiar(in, os);
            }
            apagar(c, it);
            try (InputStream in = new BufferedInputStream(new FileInputStream(tmp))) {
                return gravarMediaStore(c, nome, in, tmp.length(), PASTA_REL);
            }
        } finally {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
