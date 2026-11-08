package br.fabricaafiliados.celular;

import org.json.JSONObject;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Procura a Central na rede local: varre a /24 do celular na porta 8765 chamando /m/ping. */
final class Descoberta {
    private Descoberta() {}

    static final class Central {
        final String base;
        final String nome;

        Central(String base, String nome) {
            this.base = base;
            this.nome = nome;
        }
    }

    interface Progresso {
        void atualizar(int feitos, int total);
    }

    private static List<String> prefixosLocais(Set<String> proprios) {
        Set<String> wifi = new LinkedHashSet<>();
        Set<String> outros = new LinkedHashSet<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String nome = ni.getName() == null ? "" : ni.getName();
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress a = ia.getAddress();
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String ip = a.getHostAddress();
                    proprios.add(ip);
                    String pre = ip.substring(0, ip.lastIndexOf('.') + 1);
                    if (nome.startsWith("wlan") || nome.startsWith("eth") || nome.startsWith("ap") || nome.startsWith("swlan"))
                        wifi.add(pre);
                    else outros.add(pre);
                }
            }
        } catch (Exception ignored) {
        }
        List<String> r = new ArrayList<>(wifi.isEmpty() ? outros : wifi);
        return r.size() > 3 ? r.subList(0, 3) : r;
    }

    /** Bloqueante (rodar fora da thread principal). Retorna as Centrais encontradas. */
    static List<Central> procurar(Progresso progresso) {
        Set<String> proprios = new HashSet<>();
        List<String> prefixos = prefixosLocais(proprios);
        List<String> alvos = new ArrayList<>();
        alvos.add("10.0.2.2"); // PC visto de dentro do emulador Android
        for (String pre : prefixos)
            for (int i = 1; i <= 254; i++) {
                String ip = pre + i;
                if (!proprios.contains(ip) && !alvos.contains(ip)) alvos.add(ip);
            }
        final int total = alvos.size();
        final List<Central> achadas = Collections.synchronizedList(new ArrayList<>());
        final Set<String> vistos = Collections.synchronizedSet(new HashSet<>());
        final AtomicInteger feitos = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(40);
        for (final String ip : alvos) {
            pool.execute(() -> {
                String base = "http://" + ip + ":" + CentralApi.PORTA;
                JSONObject j = CentralApi.ping(base, 400);
                if (j != null && vistos.add(ip)) achadas.add(new Central(base, j.optString("nome", ip)));
                int f = feitos.incrementAndGet();
                if (progresso != null && (f % 16 == 0 || f == total)) progresso.atualizar(f, total);
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(90, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        pool.shutdownNow();
        synchronized (achadas) {
            return new ArrayList<>(achadas);
        }
    }
}
