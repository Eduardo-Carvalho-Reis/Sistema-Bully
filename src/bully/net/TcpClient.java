package bully.net;

import bully.config.PeerInfo;
import bully.message.Message;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Cliente TCP: abre uma conexao por mensagem (reconexao e natural a cada envio). */
public final class TcpClient {
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public TcpClient(int connectTimeoutMs, int readTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    /**
     * Envia a mensagem. Se expectReply, aguarda a resposta ate o timeout.
     * Lanca IOException (inclusive SocketTimeoutException) em caso de falha de comunicacao.
     */
    public Optional<Message> send(PeerInfo to, Message m, boolean expectReply) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(to.host(), to.port()), connectTimeoutMs);
            s.setSoTimeout(readTimeoutMs);
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
            out.write(m.encode());
            out.newLine();
            out.flush();
            if (!expectReply) return Optional.empty();
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line == null) throw new IOException("conexao encerrada sem resposta");
            return Optional.of(Message.decode(line));
        }
    }
}
