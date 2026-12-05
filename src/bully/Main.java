package bully;

import bully.config.Config;
import bully.core.BullyNode;
import bully.core.EventLog;
import bully.ui.TerminalUI;

public final class Main {
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Uso: java -cp out bully.Main <arquivo-de-configuracao.properties>");
            System.exit(1);
        }
        Config cfg = Config.load(args[0]);
        EventLog log = new EventLog(cfg);
        BullyNode node = new BullyNode(cfg, log);
        try {
            node.start();
        } catch (java.io.IOException e) {
            System.err.println("Nao foi possivel abrir a porta " + cfg.self().port() + ": " + e.getMessage());
            System.exit(2);
        }
        new TerminalUI(node, cfg, log).run();
        node.stop();
        System.exit(0);
    }
}
