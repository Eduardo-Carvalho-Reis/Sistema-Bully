package bully.core;

import bully.config.Config;
import bully.message.Message;
import bully.message.MessageType;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Historico de mensagens/eventos: memoria (consulta pela UI), arquivo e console. */
public final class EventLog {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final int MAX = 500;
    private final Deque<String> history = new ArrayDeque<>();
    private final boolean verbosePing;
    private PrintWriter file;
    private volatile boolean live = true;

    public EventLog(Config cfg) {
        this.verbosePing = cfg.verbosePing;
        try {
            Files.createDirectories(cfg.logDir);
            file = new PrintWriter(Files.newBufferedWriter(cfg.logDir.resolve("processo-" + cfg.id + ".log"),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND), true);
        } catch (IOException e) {
            file = null;
            System.err.println("Aviso: nao foi possivel abrir arquivo de log: " + e.getMessage());
        }
    }

    /** direction: ENVIADA ou RECEBIDA. Registra remetente, destinatario, tipo e horario. */
    public void message(String direction, Message m) {
        if (!verbosePing && (m.type() == MessageType.PING || m.type() == MessageType.PONG)) return;
        add(String.format("%-8s %-11s remetente=%d destinatario=%d", direction, m.type(), m.from(), m.to()));
    }

    public void info(String text) {
        add("*** " + text);
    }

    private synchronized void add(String text) {
        String line = "[" + LocalTime.now().format(FMT) + "] " + text;
        history.addLast(line);
        if (history.size() > MAX) history.removeFirst();
        if (file != null) file.println(line);
        if (live) {
            System.out.println("\r" + line);
            System.out.flush();
        }
    }

    public synchronized List<String> snapshot() {
        return new ArrayList<>(history);
    }

    public void setLive(boolean v) {
        live = v;
    }

    public boolean isLive() {
        return live;
    }
}
