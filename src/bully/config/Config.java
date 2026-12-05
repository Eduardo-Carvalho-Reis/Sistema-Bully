package bully.config;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/** Configuração do processo local, lida de um arquivo .properties. */
public final class Config {
    public final int id;
    public final String bindHost;
    public final int connectTimeoutMs;
    public final int timeoutMs;
    public final int coordinatorTimeoutMs;
    public final int monitorIntervalMs;
    public final int failureThreshold;
    public final boolean verbosePing;
    public final Path logDir;
    /** Todos os participantes (inclusive o local), ordenados por ID. */
    public final Map<Integer, PeerInfo> peers;

    private Config(Properties p) {
        this.id = Integer.parseInt(req(p, "id"));
        this.bindHost = p.getProperty("bind.host", "0.0.0.0").trim();
        this.connectTimeoutMs = intProp(p, "connect.timeout.ms", 1500);
        this.timeoutMs = intProp(p, "timeout.ms", 2000);
        this.coordinatorTimeoutMs = intProp(p, "coordinator.timeout.ms", 6000);
        this.monitorIntervalMs = intProp(p, "monitor.interval.ms", 2000);
        this.failureThreshold = intProp(p, "failure.threshold", 2);
        this.verbosePing = Boolean.parseBoolean(p.getProperty("log.ping", "false").trim());
        this.logDir = Path.of(p.getProperty("log.dir", "logs").trim());

        Map<Integer, PeerInfo> map = new TreeMap<>();
        for (String key : p.stringPropertyNames()) {
            if (!key.startsWith("peer.")) continue;
            int pid = Integer.parseInt(key.substring(5).trim());
            String v = p.getProperty(key).trim();
            int idx = v.lastIndexOf(':');
            if (idx < 0) throw new IllegalArgumentException("Formato invalido em " + key + " (use IP:PORTA)");
            map.put(pid, new PeerInfo(pid, v.substring(0, idx).trim(), Integer.parseInt(v.substring(idx + 1).trim())));
        }
        if (!map.containsKey(id)) throw new IllegalArgumentException("peer." + id + " (o proprio processo) nao esta no arquivo");
        this.peers = Collections.unmodifiableMap(map);
    }

    public static Config load(String path) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(Path.of(path))) {
            p.load(r);
        }
        return new Config(p);
    }

    public PeerInfo self() {
        return peers.get(id);
    }

    public List<Integer> otherIds() {
        List<Integer> l = new ArrayList<>();
        for (int i : peers.keySet()) if (i != id) l.add(i);
        return l;
    }

    public List<Integer> higherIds() {
        List<Integer> l = new ArrayList<>();
        for (int i : peers.keySet()) if (i > id) l.add(i);
        return l;
    }

    private static String req(Properties p, String k) {
        String v = p.getProperty(k);
        if (v == null) throw new IllegalArgumentException("Propriedade obrigatoria ausente: " + k);
        return v.trim();
    }

    private static int intProp(Properties p, String k, int def) {
        String v = p.getProperty(k);
        return v == null ? def : Integer.parseInt(v.trim());
    }
}
