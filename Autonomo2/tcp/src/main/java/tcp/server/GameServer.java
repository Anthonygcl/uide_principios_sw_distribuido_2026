package tcp.server;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

import common.protocol.Protocol;
import common.util.Log;

/**
 * Servidor TCP del juego. Acepta conexiones en un bucle y entrega cada cliente a un hilo
 * ({@link ClientHandler}); cuando un cliente se va, el servidor sigue disponible para los demás.
 *
 * Uso: GameServer [puerto]      (por defecto 8080)
 * Propiedades: -Dgame.img.dir=img   -Dgame.leaderboard=leaderboard.json
 */
public class GameServer {

    static final int MAX_CLIENTS = 50;

    private final int port;
    private final CharacterRepository repository;
    private final Leaderboard leaderboard;
    private final Semaphore slots = new Semaphore(MAX_CLIENTS);
    private final ExecutorService pool = Executors.newCachedThreadPool();

    public GameServer(int port, CharacterRepository repository, Leaderboard leaderboard) {
        this.port = port;
        this.repository = repository;
        this.leaderboard = leaderboard;
    }

    public void run() throws IOException {
        try (ServerSocket server = new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(port));
            Log.info("Servidor TCP escuchando en el puerto %d (%d personajes, máximo %d clientes)",
                    port, repository.all().size(), MAX_CLIENTS);

            while (true) {
                Socket client = server.accept();
                if (!slots.tryAcquire()) {
                    rejectBusy(client);
                    continue;
                }
                pool.execute(() -> {
                    try {
                        new ClientHandler(client, repository, leaderboard).run();
                    } finally {
                        slots.release();
                    }
                });
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private static void rejectBusy(Socket client) {
        try (Socket s = client;
             OutputStreamWriter w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)) {
            w.write(Protocol.error(Protocol.ERR_SERVER_BUSY, "Servidor lleno, intenta más tarde").toString() + "\n");
            w.flush();
        } catch (IOException ignored) {
            // el cliente ya se fue
        }
    }

    public static void main(String[] args) {
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido: '" + args[0] + "' (debe ser un número entre 1 y 65535)");
                System.exit(1);
            }
        }
        Path imgDir = Paths.get(System.getProperty("game.img.dir", "img"));
        Path boardFile = Paths.get(System.getProperty("game.leaderboard", "leaderboard.json"));
        try {
            CharacterRepository repo = CharacterRepository.load(imgDir);
            new GameServer(port, repo, new Leaderboard(boardFile)).run();
        } catch (IOException e) {
            System.err.println("No se pudo iniciar el servidor: " + e.getMessage());
            System.exit(1);
        }
    }
}
