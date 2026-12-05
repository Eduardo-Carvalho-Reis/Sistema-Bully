package bully.net;

import bully.message.Message;

/** Callback do servidor TCP. Retorna a resposta (mesma conexao) ou null se nao houver. */
public interface MessageListener {
    Message onMessage(Message m);
}
