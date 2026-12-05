package bully.message;

public enum MessageType {
    /** Pedido de eleicao enviado a processos de ID maior. */
    ELECTION,
    /** Resposta de um processo ativo de ID maior. */
    OK,
    /** Anuncio do novo coordenador. */
    COORDINATOR,
    /** Auxiliar (deteccao de falhas): sondagem de disponibilidade. */
    PING,
    /** Auxiliar (deteccao de falhas): resposta ao PING. */
    PONG
}
