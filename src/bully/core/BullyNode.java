package bully.core;

import bully.config.Config;
import bully.config.PeerInfo;
import bully.message.Message;
import bully.message.MessageHandler;
import bully.message.MessageType;
import bully.net.TcpClient;
import bully.net.TcpServer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Logica do Algoritmo do Valentao (Bully) + deteccao de falhas por timeout. */
public final class BullyNode {
    private final Config cfg;
    private final EventLog log;
    private final TcpClient client;
    private final TcpServer server;

    private final Map<Integer, PeerStatus> status = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> failures = new ConcurrentHashMap<>();
    private volatile int coordinatorId = -1;
    private volatile NodeState state = NodeState.STARTING;
    private final AtomicBoolean electing = new AtomicBoolean(false);
    private final Object coordLock = new Object();
    private long coordEpoch = 0; // incrementa a cada COORDINATOR aceito (protegido por coordLock)
    private volatile boolean running = true;

    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "bully-worker");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "bully-monitor");
        t.setDaemon(true);
        return t;
    });

    public BullyNode(Config cfg, EventLog log) {
        this.cfg = cfg;
        this.log = log;
        this.client = new TcpClient(cfg.connectTimeoutMs, cfg.timeoutMs);
        this.server = new TcpServer(cfg.bindHost, cfg.self().port(), cfg.coordinatorTimeoutMs + cfg.timeoutMs,
                new MessageHandler(this, log));
        for (int id : cfg.peers.keySet()) status.put(id, id == cfg.id ? PeerStatus.ACTIVE : PeerStatus.UNKNOWN);
    }

    // ---------------------------------------------------------------- ciclo de vida

    public void start() throws IOException {
        server.start();
        log.info("Processo " + cfg.id + " escutando em " + cfg.bindHost + ":" + cfg.self().port());
        monitor.scheduleWithFixedDelay(this::monitorTick, cfg.monitorIntervalMs, cfg.monitorIntervalMs, TimeUnit.MILLISECONDS);
        // Ao entrar (ou voltar) na rede, inicia eleicao: se for o maior ID ativo, assume a coordenacao.
        pool.submit(() -> {
            sleep(500);
            startElection("processo iniciado/retornou a rede");
        });
    }

    public void stop() {
        running = false;
        server.stop();
        monitor.shutdownNow();
        pool.shutdownNow();
    }

    // ---------------------------------------------------------------- algoritmo

    /** Inicia uma eleicao (ignora se ja houver uma em andamento neste processo). */
    public void startElection(String reason) {
        if (!electing.compareAndSet(false, true)) {
            log.info("Eleicao ja em andamento; nova solicitacao ignorada (" + reason + ")");
            return;
        }
        pool.submit(() -> {
            try {
                runElection(reason);
            } catch (Exception e) {
                log.info("Erro na eleicao: " + e);
            } finally {
                electing.set(false);
            }
        });
    }

    private void runElection(String reason) throws InterruptedException {
        boolean retry;
        do {
            retry = false;
            state = NodeState.ELECTING;
            log.info("ELEICAO iniciada por " + cfg.id + " (" + reason + ")");
            long epochBefore;
            synchronized (coordLock) {
                epochBefore = coordEpoch;
            }

            // 1) ELECTION para todos os IDs maiores, em paralelo
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int hid : cfg.higherIds()) {
                tasks.add(() -> {
                    Optional<Message> r = send(hid, MessageType.ELECTION, true);
                    return r.isPresent() && r.get().type() == MessageType.OK;
                });
            }
            boolean anyOk = false;
            for (Future<Boolean> f : pool.invokeAll(tasks)) {
                try {
                    if (f.get()) anyOk = true;
                } catch (Exception ignored) {
                }
            }

            if (!anyOk) {
                // 2) Ninguem superior respondeu: este processo vence.
                becomeCoordinator();
                return;
            }

            // 3) Algum superior respondeu OK: aguarda COORDINATOR.
            log.info("Recebeu OK de processo superior; aguardando COORDINATOR por " + cfg.coordinatorTimeoutMs + " ms");
            long deadline = System.currentTimeMillis() + cfg.coordinatorTimeoutMs;
            synchronized (coordLock) {
                long rem;
                while (coordEpoch == epochBefore && (rem = deadline - System.currentTimeMillis()) > 0 && running) {
                    coordLock.wait(rem);
                }
                if (coordEpoch == epochBefore) retry = true;
            }
            if (retry) log.info("COORDINATOR nao chegou no prazo; reiniciando eleicao");
        } while (retry && running);
    }

    private void becomeCoordinator() {
        coordinatorId = cfg.id;
        state = NodeState.COORDINATOR;
        log.info("Nenhum processo superior respondeu: processo " + cfg.id + " se declara COORDENADOR");
        List<Callable<Void>> tasks = new ArrayList<>();
        for (int other : cfg.otherIds()) {
            tasks.add(() -> {
                send(other, MessageType.COORDINATOR, false);
                return null;
            });
        }
        try {
            pool.invokeAll(tasks);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Chamado quando chega COORDINATOR. */
    public void onCoordinator(int from) {
        if (from < cfg.id) {
            // Um ID menor anuncia coordenacao enquanto este processo (maior) esta ativo: assume via nova eleicao.
            log.info("COORDINATOR recebido de ID menor (" + from + "); iniciando eleicao para assumir");
            startElection("COORDINATOR de processo com ID menor");
            return;
        }
        synchronized (coordLock) {
            coordinatorId = from;
            state = NodeState.FOLLOWER;
            coordEpoch++;
            coordLock.notifyAll();
        }
        log.info("Novo coordenador reconhecido: processo " + from);
    }

    // ---------------------------------------------------------------- deteccao de falhas

    private void monitorTick() {
        try {
            List<Callable<Void>> pings = new ArrayList<>();
            for (int id : cfg.otherIds()) {
                pings.add(() -> {
                    send(id, MessageType.PING, true);
                    return null;
                });
            }
            pool.invokeAll(pings);
            evaluate();
        } catch (Throwable t) {
            // o monitor nunca deve morrer
        }
    }

    private void evaluate() {
        if (electing.get() || !running) return;
        int c = coordinatorId;
        if (c == -1) {
            startElection("nenhum coordenador conhecido");
        } else if (c != cfg.id && status.get(c) == PeerStatus.SUSPECTED) {
            log.info("Coordenador " + c + " nao responde (suspeito de falha)");
            startElection("coordenador " + c + " suspeito de falha");
        } else if (c < cfg.id) {
            startElection("existe coordenador com ID menor (" + c + ")");
        } else if (c == cfg.id && state == NodeState.COORDINATOR) {
            // Se um processo de ID maior voltar a responder após uma partição
            // de rede, o coordenador menor precisa iniciar uma nova eleição.
            // Sem isso, os dois lados poderiam continuar acreditando que são
            // coordenadores até uma eleição manual ou reinicialização.
            for (int higher : cfg.higherIds()) {
                if (status.get(higher) == PeerStatus.ACTIVE) {
                    log.info("Processo superior " + higher + " voltou a responder; iniciando nova eleicao");
                    startElection("processo superior " + higher + " voltou a responder");
                    return;
                }
            }
        }
    }

    // ---------------------------------------------------------------- envio

    private Optional<Message> send(int to, MessageType type, boolean expectReply) {
        PeerInfo p = cfg.peers.get(to);
        Message m = Message.of(type, cfg.id, to);
        log.message("ENVIADA", m);
        try {
            Optional<Message> r = client.send(p, m, expectReply);
            if (expectReply && r.isEmpty()) {
                markFailure(to);
            } else {
                markAlive(to);
            }
            r.ifPresent(x -> log.message("RECEBIDA", x));
            return r;
        } catch (IOException e) {
            if (type != MessageType.PING || cfg.verbosePing) {
                log.info("Falha de comunicacao com " + to + " (" + p.address() + "): " + e.getClass().getSimpleName());
            }
            markFailure(to);
            return Optional.empty();
        }
    }

    public void markAlive(int id) {
        if (!status.containsKey(id) || id == cfg.id) return;
        failures.put(id, 0);
        PeerStatus old = status.put(id, PeerStatus.ACTIVE);
        if (old == PeerStatus.SUSPECTED) log.info("Processo " + id + " voltou a responder");
    }

    private void markFailure(int id) {
        int n = failures.merge(id, 1, Integer::sum);
        if (n >= cfg.failureThreshold && status.get(id) != PeerStatus.SUSPECTED) {
            status.put(id, PeerStatus.SUSPECTED);
            log.info("Processo " + id + " marcado como SUSPEITO (" + n + " falhas consecutivas; pode ser falha de rede, nao necessariamente queda)");
        }
    }

    // ---------------------------------------------------------------- consulta

    public int id() {
        return cfg.id;
    }

    public int coordinatorId() {
        return coordinatorId;
    }

    public NodeState state() {
        return state;
    }

    public PeerStatus statusOf(int id) {
        return status.get(id);
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
