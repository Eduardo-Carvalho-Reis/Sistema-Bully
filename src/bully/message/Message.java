package bully.message;

/** Mensagem trafegada em uma linha de texto: TIPO;remetente;destinatario;timestamp */
public record Message(MessageType type, int from, int to, long timestamp) {

    public static Message of(MessageType type, int from, int to) {
        return new Message(type, from, to, System.currentTimeMillis());
    }

    public String encode() {
        return type + ";" + from + ";" + to + ";" + timestamp;
    }

    public static Message decode(String line) {
        String[] f = line.trim().split(";");
        if (f.length != 4) throw new IllegalArgumentException("Mensagem malformada: " + line);
        return new Message(MessageType.valueOf(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Long.parseLong(f[3]));
    }
}
