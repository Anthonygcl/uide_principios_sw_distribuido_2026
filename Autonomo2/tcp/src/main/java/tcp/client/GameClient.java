package tcp.client;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.SwingUtilities;

import org.json.JSONArray;
import org.json.JSONObject;

import common.protocol.Protocol;
import common.protocol.ProtocolException;
import common.ui.ClientGui;
import common.util.ImageUtil;
import common.util.LineReader;

/**
 * Cliente TCP del juego con interfaz gráfica.
 *
 * Uso: GameClient [host] [puerto]     (por defecto localhost 8080)
 *
 * Hilos: la interfaz corre en el hilo de Swing; un hilo lector recibe los mensajes del servidor;
 * un hilo de envío escribe en el socket (así la ventana nunca se bloquea esperando a la red).
 */
public class GameClient implements ClientGui.Listener {

    private static final int MAX_LINE = 4 * 1024 * 1024; // las imágenes llegan en base64 dentro del JSON
    private static final int CONNECT_TIMEOUT_MS = 5000;

    private final String host;
    private final int port;
    private final ClientGui gui;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tcp-sender");
        t.setDaemon(true);
        return t;
    });

    private volatile Socket socket;
    private volatile BufferedWriter out;
    private volatile boolean connected;
    private volatile boolean awaitingWelcome; // se envió "hello" y aún no llegó "welcome"
    private static final int REVEAL_HOLD_MS = 2000; // tiempo que se deja ver la imagen revelada tras acertar
    private long revealHoldUntil;                    // hasta cuándo no se reemplaza la imagen revelada

    public GameClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.gui = new ClientGui("Adivina el personaje (TCP) — " + host + ":" + port);
        gui.setListener(this);
        gui.setNameButtonText("Entrar al juego");
        gui.setStatus("Sin conexión");
        gui.println("Servidor: " + host + ":" + port);
        gui.println("Escribe tu nombre y pulsa «Entrar al juego».");
        gui.setMode(ClientGui.Mode.NAME);
    }

    public ClientGui gui() {
        return gui;
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : Protocol.DEFAULT_HOST;
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido: '" + args[1] + "' (debe ser un número entre 1 y 65535)");
                System.exit(1);
            }
        }
        final String h = host;
        final int p = port;
        SwingUtilities.invokeLater(() -> new GameClient(h, p).gui.setVisible(true));
    }

    // ------------------------------------------------------------------ eventos de la ventana

    @Override
    public void onName(String name) {
        gui.setMode(ClientGui.Mode.OFF);
        awaitingWelcome = true;
        sender.execute(() -> {
            if (!connected && !connect()) {
                awaitingWelcome = false;
                gui.setMode(ClientGui.Mode.NAME);
                return;
            }
            write(Protocol.message(Protocol.HELLO, new JSONObject().put("name", name)));
        });
    }

    /** El campo de texto acepta también los comandos escritos: "more", "next" o "guess <respuesta>". */
    @Override
    public void onGuess(String text) {
        String t = text.trim();
        String lower = t.toLowerCase(Locale.ROOT);
        if (lower.equals("more")) {
            onMore();
        } else if (lower.equals("next")) {
            onNext();
        } else {
            if (lower.startsWith("guess ")) {
                t = t.substring(6).trim();
            }
            if (t.isEmpty()) {
                gui.println("Escribe tu respuesta (el nombre del personaje).");
                return;
            }
            send(Protocol.message(Protocol.GUESS, new JSONObject().put("answer", t)));
        }
    }

    @Override
    public void onMore() {
        send(Protocol.message(Protocol.MORE));
    }

    @Override
    public void onNext() {
        send(Protocol.message(Protocol.NEXT));
    }

    @Override
    public void onContinue(boolean again) {
        gui.setMode(ClientGui.Mode.OFF);
        send(Protocol.message(Protocol.CONTINUE, new JSONObject().put("continue", again)));
    }

    @Override
    public void onClose() {
        if (connected) {
            try {
                BufferedWriter w = out;
                w.write(Protocol.message(Protocol.QUIT).toString() + "\n");
                w.flush();
            } catch (IOException | RuntimeException ignored) {
                // cerramos de todos modos
            }
        }
        closeSocket();
    }

    // ------------------------------------------------------------------ red

    private boolean connect() {
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            socket = s;
            out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
            connected = true;
            Thread reader = new Thread(() -> readLoop(s), "tcp-reader");
            reader.setDaemon(true);
            reader.start();
            gui.setStatus("Conectado a " + host + ":" + port);
            return true;
        } catch (IOException e) {
            gui.println("No se pudo conectar a " + host + ":" + port + " — " + e.getMessage());
            gui.setStatus("Sin conexión");
            return false;
        }
    }

    private void send(JSONObject msg) {
        sender.execute(() -> write(msg));
    }

    private void write(JSONObject msg) {
        try {
            BufferedWriter w = out;
            w.write(msg.toString());
            w.write('\n');
            w.flush();
        } catch (IOException | RuntimeException e) {
            gui.println("Error de red al enviar: " + e.getMessage());
            disconnected();
        }
    }

    private void readLoop(Socket s) {
        try {
            LineReader in = new LineReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8), MAX_LINE);
            String line;
            while ((line = in.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                try {
                    handle(Protocol.parse(line));
                } catch (ProtocolException e) {
                    gui.println("Mensaje inválido del servidor: " + e.getMessage());
                }
            }
            if (connected) {
                gui.println("El servidor cerró la conexión.");
            }
        } catch (IOException e) {
            if (connected) {
                gui.println("Conexión perdida: " + e.getMessage());
            }
        }
        disconnected();
    }

    private void disconnected() {
        connected = false;
        awaitingWelcome = false;
        closeSocket();
        gui.stopCountdown();
        gui.setStatus("Sin conexión");
        gui.setNameButtonText("Entrar al juego");
        gui.setMode(ClientGui.Mode.NAME);
    }

    private void closeSocket() {
        Socket s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // nada que hacer
            }
        }
    }

    // ------------------------------------------------------------------ mensajes del servidor

    private void handle(JSONObject msg) {
        JSONObject p = Protocol.payload(msg);
        switch (Protocol.type(msg)) {
            case Protocol.WELCOME:
                awaitingWelcome = false;
                gui.clearOutput();
                revealHoldUntil = 0;
                gui.showImage(null, "", 0);
                gui.println(p.optString("message"));
                gui.println("Reglas: adivina " + p.optInt("needed") + " personajes distintos en "
                        + p.optInt("timeLimitSeconds") + " segundos. Cada personaje tiene "
                        + p.optInt("totalHints") + " frases y una imagen que se aclara con cada pista (usa «more»).");
                gui.println("Comandos: guess (escribe el nombre), more (otra frase), next (otro personaje).");
                printLeaderboard("Marcador actual", p.optJSONArray("leaderboard"));
                break;

            case Protocol.QUESTION:
                gui.startCountdown(p.optInt("remainingSeconds"));
                gui.setMode(ClientGui.Mode.PLAYING);
                updateStatus(p.optInt("score"), p.optInt("round") - 1, p.optInt("needed"));
                showClueImage(p);
                gui.println("");
                gui.println("— Personaje " + p.optInt("round") + " de " + p.optInt("needed") + " —");
                gui.println("Pista " + p.optInt("hint") + "/" + p.optInt("totalHints") + ": «"
                        + p.optString("phrase") + "» (vale " + p.optInt("worth") + " puntos)");
                break;

            case Protocol.HINT:
                gui.startCountdown(p.optInt("remainingSeconds"));
                showClueImage(p);
                gui.println("Pista " + p.optInt("hint") + "/" + p.optInt("totalHints") + ": «"
                        + p.optString("phrase") + "» (vale " + p.optInt("worth") + " puntos)");
                break;

            case Protocol.RESULT:
                gui.startCountdown(p.optInt("remainingSeconds"));
                updateStatus(p.optInt("score"), p.optInt("found"), p.optInt("needed"));
                if (p.optBoolean("correct")) {
                    gui.println("✔ " + p.optString("message"));
                    showImage(p, p.optString("character"), 0);
                    revealHoldUntil = System.currentTimeMillis() + REVEAL_HOLD_MS;
                } else {
                    gui.println("✘ " + p.optString("message") + " (ahora vale " + p.optInt("worth") + " puntos)");
                }
                break;

            case Protocol.GAME_OVER:
                gui.stopCountdown();
                gui.setMode(ClientGui.Mode.OFF);
                gui.println("");
                gui.println(p.optBoolean("won") ? "★ VICTORIA ★" : "✖ DERROTA ✖");
                gui.println(p.optString("message"));
                if (p.optBoolean("won")) {
                    gui.println("Bonus de tiempo: +" + p.optInt("timeBonus") + " puntos");
                } else if (!p.isNull("answer") && p.has("answer")) {
                    gui.println("El personaje pendiente era: " + p.optString("answer"));
                }
                gui.println("Tu posición en el marcador: " + (p.optInt("rank") > 0 ? "#" + p.optInt("rank") : "fuera del top"));
                showImage(p, p.optBoolean("won") ? "¡Felicidades!" : "Derrota", holdRemaining());
                printLeaderboard("Marcador", p.optJSONArray("leaderboard"));
                break;

            case Protocol.CONTINUE_PROMPT:
                gui.println("");
                gui.println("¿Quieres jugar otra vez?");
                gui.setMode(ClientGui.Mode.CONTINUE);
                break;

            case Protocol.BYE:
                gui.println(p.optString("message"));
                break;

            case Protocol.ERROR:
                gui.println("⚠ Error [" + p.optString("code") + "]: " + p.optString("message"));
                // si el error llega antes de empezar (p. ej. nombre inválido) hay que poder reintentar
                if (awaitingWelcome) {
                    awaitingWelcome = false;
                    gui.setMode(ClientGui.Mode.NAME);
                }
                break;

            default:
                gui.println("Mensaje desconocido del servidor: " + msg);
        }
    }

    private void updateStatus(int score, int found, int needed) {
        gui.setStatus("Puntos: " + score + "   |   Aciertos: " + found + "/" + needed);
    }

    /** Imagen que acompaña a una pregunta o pista: pixelada al principio y más nítida con cada pista. */
    private void showClueImage(JSONObject payload) {
        showImage(payload, "¿Quién es? · pista " + payload.optInt("hint") + "/" + payload.optInt("totalHints"),
                holdRemaining());
    }

    /** Milisegundos que faltan para que termine el tiempo en que se muestra la imagen revelada. */
    private int holdRemaining() {
        return (int) Math.max(0, revealHoldUntil - System.currentTimeMillis());
    }

    private void showImage(JSONObject payload, String caption, int delayMillis) {
        JSONObject img = payload.optJSONObject("image");
        if (img == null) {
            return;
        }
        try {
            gui.showImage(ImageUtil.decode(img), caption, delayMillis);
        } catch (IOException e) {
            gui.println("No se pudo mostrar la imagen: " + e.getMessage());
        }
    }

    private void printLeaderboard(String title, JSONArray board) {
        gui.println("");
        gui.println("== " + title + " ==");
        if (board == null || board.length() == 0) {
            gui.println("(todavía no hay partidas)");
            return;
        }
        for (int i = 0; i < board.length(); i++) {
            JSONObject e = board.getJSONObject(i);
            gui.println(e.getInt("rank") + ". " + e.getString("name") + " — " + e.getInt("score") + " pts ("
                    + (e.getBoolean("won") ? "ganó" : "perdió") + ", " + e.getInt("seconds") + " s)");
        }
    }
}
