package bully.ui;

import bully.config.Config;
import bully.config.PeerInfo;
import bully.core.BullyNode;
import bully.core.EventLog;
import bully.core.PeerStatus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/** Interface de terminal. */
public final class TerminalUI {
    private final BullyNode node;
    private final Config cfg;
    private final EventLog log;

    public TerminalUI(BullyNode node, Config cfg, EventLog log) {
        this.node = node;
        this.cfg = cfg;
        this.log = log;
    }

    /** Retorna ao digitar "0" (sair). Se a entrada padrao fechar, o processo continua ativo. */
    public void run() throws IOException, InterruptedException {
        System.out.println("=== Algoritmo do Valentao (Bully) ===");
        System.out.println("Processo local: ID " + cfg.id + " em " + cfg.self().address());
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            menu();
            String line = in.readLine();
            if (line == null) {
                Thread.currentThread().join(); // sem terminal: segue como servico
            }
            switch (line.trim()) {
                case "1" -> status();
                case "2" -> participants();
                case "3" -> history();
                case "4" -> node.startElection("iniciada manualmente");
                case "5" -> {
                    log.setLive(!log.isLive());
                    System.out.println("Log ao vivo: " + (log.isLive() ? "LIGADO" : "DESLIGADO"));
                }
                case "0" -> {
                    System.out.println("Encerrando processo " + cfg.id + "...");
                    return;
                }
                default -> System.out.println("Opcao invalida.");
            }
        }
    }

    private void menu() {
        System.out.println();
        System.out.println("[1] Estado do sistema  [2] Participantes  [3] Historico de mensagens");
        System.out.println("[4] Iniciar eleicao    [5] Alternar log ao vivo  [0] Sair");
        System.out.print("> ");
        System.out.flush();
    }

    private void status() {
        System.out.println("--- Estado do sistema ---");
        System.out.println("Processo local : ID " + cfg.id + " (" + cfg.self().address() + ")");
        System.out.println("Estado local   : " + node.state());
        int c = node.coordinatorId();
        System.out.println("Coordenador    : " + (c == -1 ? "desconhecido" : "processo " + c + (c == cfg.id ? " (este processo)" : "")));
        participants();
    }

    private void participants() {
        System.out.println("--- Participantes conhecidos ---");
        System.out.printf("%-4s %-22s %-10s %s%n", "ID", "ENDERECO", "ESTADO", "OBS");
        for (PeerInfo p : cfg.peers.values()) {
            PeerStatus s = node.statusOf(p.id());
            String obs = "";
            if (p.id() == cfg.id) obs += "local ";
            if (p.id() == node.coordinatorId()) obs += "COORDENADOR";
            String label = s == PeerStatus.SUSPECTED ? "SUSPEITO" : s == PeerStatus.ACTIVE ? "ATIVO" : "DESCONHECIDO";
            System.out.printf("%-4d %-22s %-10s %s%n", p.id(), p.address(), label, obs.trim());
        }
        System.out.println("(SUSPEITO = sem resposta dentro do timeout; nao e confirmacao de queda)");
    }

    private void history() {
        System.out.println("--- Historico (ultimas 40 linhas) ---");
        var l = log.snapshot();
        for (int i = Math.max(0, l.size() - 40); i < l.size(); i++) System.out.println(l.get(i));
    }
}
