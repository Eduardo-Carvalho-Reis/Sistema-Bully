package bully.message;

import bully.core.BullyNode;
import bully.core.EventLog;
import bully.net.MessageListener;

/** Trata cada mensagem recebida pela rede e decide a resposta. */
public final class MessageHandler implements MessageListener {
    private final BullyNode node;
    private final EventLog log;

    public MessageHandler(BullyNode node, EventLog log) {
        this.node = node;
        this.log = log;
    }

    @Override
    public Message onMessage(Message m) {
        log.message("RECEBIDA", m);
        node.markAlive(m.from());
        Message reply = null;
        switch (m.type()) {
            case ELECTION -> {
                if (m.from() < node.id()) {
                    reply = Message.of(MessageType.OK, node.id(), m.from());
                    node.startElection("ELECTION recebido de " + m.from());
                }
            }
            case COORDINATOR -> node.onCoordinator(m.from());
            case PING -> reply = Message.of(MessageType.PONG, node.id(), m.from());
            default -> { /* OK e PONG chegam como resposta na mesma conexao */ }
        }
        if (reply != null) log.message("ENVIADA", reply);
        return reply;
    }
}
