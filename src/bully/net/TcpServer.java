package bully.net;

import bully.message.Message;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Servidor TCP: uma thread aceita conexoes e cada conexao e tratada em outra thread. */
public final class TcpServer {
    private final String bindHost;
    private final int port;
    private final int readTimeoutMs;
    private final MessageListener listener;
    private final ExecutorService workers = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tcp-worker");
        t.setDaemon(true);
        return t;
    });
    private ServerSocket server;
    private volatile boolean running;

    public TcpServer(String bindHost, int port, int readTimeoutMs, MessageListener listener) {
        this.bindHost = bindHost;
        this.port = port;
        this.readTimeoutMs = readTimeoutMs;
        this.listener = listener;
    }

    /** Abre a porta (lanca IOException se estiver ocupada) e inicia a thread de aceitacao. */
    public void start() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(bindHost, port));
        running = true;
        Thread acceptor = new Thread(this::acceptLoop, "tcp-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                workers.submit(() -> handle(s));
            } catch (IOException e) {
                if (!running) return;
                // erro transitorio de accept: continua escutando
            }
        }
    }

    private void handle(Socket s) {
        try (s;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {
            s.setSoTimeout(readTimeoutMs);
            String line = in.readLine();
            if (line == null) return;
            Message reply = listener.onMessage(Message.decode(line));
            if (reply != null) {
                out.write(reply.encode());
                out.newLine();
                out.flush();
            }
        } catch (Exception e) {
            // conexao quebrada ou mensagem invalida: ignora sem derrubar o processo
        }
    }

    public void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
    }
}
