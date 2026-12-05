package bully.config;

/** Identificação de um participante: ID numérico, endereço IP/host e porta TCP. */
public record PeerInfo(int id, String host, int port) {
    public String address() {
        return host + ":" + port;
    }
}
