package tcp.server;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import org.json.JSONObject;

import common.protocol.Protocol;
import common.protocol.ProtocolException;
import common.util.ImageUtil;
import common.util.LineReader;
import common.util.Log;

/**
 * Atiende a UN cliente en su propio hilo.
 *
 * Estados de la conexión:
 * <pre>
 *   AWAIT_HELLO --hello--> PLAYING --(gana o se acaba el tiempo)--> AWAIT_CONTINUE
 *                             ^                                          |
 *                             +--------------- continue(true) -----------+
 *                                              continue(false) / quit -> se cierra este cliente
 * </pre>
 * El minuto de juego se controla con el timeout del socket (SO_TIMEOUT): mientras se juega, cada
 * lectura espera como máximo el tiempo restante; si vence, la partida se pierde aunque el cliente
 * no haya enviado nada.
 */
class ClientHandler implements Runnable {

    private enum State { AWAIT_HELLO, PLAYING, AWAIT_CONTINUE }

    static final int MAX_LINE = 4096;          // tamaño máximo de un mensaje del cliente
    static final int IDLE_TIMEOUT_MS = 120_000; // inactividad permitida fuera de la partida
    private static final int LEADERBOARD_SIZE = 10;

    private final Socket socket;
    private final CharacterRepository repository;
    private final Leaderboard leaderboard;
    private final Random random = new Random();
    private final String peer;

    private LineReader in;
    private BufferedWriter out;
    private State state = State.AWAIT_HELLO;
    private String playerName = "?";
    private GameSession session;

    ClientHandler(Socket socket, CharacterRepository repository, Leaderboard leaderboard) {
        this.socket = socket;
        this.repository = repository;
        this.leaderboard = leaderboard;
        this.peer = String.valueOf(socket.getRemoteSocketAddress());
    }

    @Override
    public void run() {
        Log.info("[%s] conectado", peer);
        try (Socket s = socket) {
            in = new LineReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8), MAX_LINE);
            out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
            loop();
        } catch (IOException e) {
            Log.info("[%s] conexión interrumpida: %s", peer, e.getMessage());
        } catch (RuntimeException e) {
            Log.info("[%s] error inesperado: %s", peer, e);
            try {
                send(Protocol.error(Protocol.ERR_SERVER, "Error interno del servidor"));
            } catch (IOException ignored) {
                // el cliente ya no está
            }
        }
        Log.info("[%s] desconectado (%s)", peer, playerName);
    }

    // ------------------------------------------------------------------ bucle principal

    private void loop() throws IOException {
        while (true) {
            // Mientras se juega, la lectura espera como máximo lo que queda de tiempo.
            if (state == State.PLAYING) {
                if (session.checkExpired()) {
                    endGame();
                    continue;
                }
                socket.setSoTimeout((int) Math.max(1, session.remainingMillis()));
            } else {
                socket.setSoTimeout(IDLE_TIMEOUT_MS);
            }

            String line;
            try {
                line = in.readLine();
            } catch (SocketTimeoutException e) {
                in.discardPartial();
                if (state == State.PLAYING) {
                    continue; // el while comprueba el tiempo y cierra la partida
                }
                send(Protocol.message(Protocol.BYE, new JSONObject()
                        .put("message", "Conexión cerrada por inactividad")));
                return;
            } catch (LineReader.LineTooLongException e) {
                send(Protocol.error(Protocol.ERR_MESSAGE_TOO_LONG,
                        "El mensaje supera los " + MAX_LINE + " caracteres; se cierra la conexión"));
                return;
            }

            if (line == null) {
                return; // el cliente cerró la conexión
            }
            if (line.trim().isEmpty()) {
                continue;
            }

            try {
                JSONObject msg = Protocol.parse(line);
                if (!dispatch(msg)) {
                    return;
                }
            } catch (ProtocolException e) {
                Log.info("[%s] error %s: %s", peer, e.getCode(), e.getMessage());
                send(Protocol.error(e.getCode(), e.getMessage()));
            }
        }
    }

    /** Ejecuta un comando. Devuelve false cuando hay que cerrar la conexión. */
    private boolean dispatch(JSONObject msg) throws IOException, ProtocolException {
        String type = Protocol.type(msg);
        JSONObject payload = Protocol.payload(msg);
        Log.info("[%s] <- %s", peer, type);

        switch (type) {
            case Protocol.HELLO:
                requireState(type, State.AWAIT_HELLO, "ya te presentaste");
                playerName = Protocol.requireName(payload);
                send(welcome());
                startGame();
                return true;

            case Protocol.GUESS:
                requireState(type, State.PLAYING, "no hay una partida en curso");
                if (expiredNow()) {
                    return true;
                }
                handleGuess(Protocol.requireString(payload, "answer", 100));
                return true;

            case Protocol.MORE:
                requireState(type, State.PLAYING, "no hay una partida en curso");
                if (expiredNow()) {
                    return true;
                }
                handleMore();
                return true;

            case Protocol.NEXT:
                requireState(type, State.PLAYING, "no hay una partida en curso");
                if (expiredNow()) {
                    return true;
                }
                session.next();
                sendQuestion();
                return true;

            case Protocol.CONTINUE:
                requireState(type, State.AWAIT_CONTINUE, "el servidor no te ha preguntado si quieres seguir");
                if (Protocol.requireBoolean(payload, "continue")) {
                    startGame();
                    return true;
                }
                send(Protocol.message(Protocol.BYE, new JSONObject()
                        .put("message", "¡Gracias por jugar, " + playerName + "!")));
                return false;

            case Protocol.QUIT:
                send(Protocol.message(Protocol.BYE, new JSONObject()
                        .put("message", "Hasta pronto, " + (state == State.AWAIT_HELLO ? "jugador" : playerName))));
                return false;

            default:
                throw new ProtocolException(Protocol.ERR_UNKNOWN_TYPE,
                        "Tipo de mensaje desconocido: '" + type + "'");
        }
    }

    private void requireState(String type, State expected, String why) throws ProtocolException {
        if (state != expected) {
            throw new ProtocolException(Protocol.ERR_INVALID_STATE,
                    "El comando '" + type + "' no es válido ahora (" + why + "). Estado actual: " + state);
        }
    }

    /** Si el tiempo ya venció, cierra la partida y avisa. */
    private boolean expiredNow() throws IOException {
        if (session.checkExpired()) {
            endGame();
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ partida

    private void startGame() throws IOException, ProtocolException {
        session = new GameSession(repository.all(), random, System::currentTimeMillis,
                GameSession.TIME_LIMIT_SECONDS * 1000L);
        session.start();
        state = State.PLAYING;
        Log.info("[%s] %s empieza una partida", peer, playerName);
        sendQuestion();
    }

    private void handleGuess(String answer) throws IOException, ProtocolException {
        GameSession.GuessOutcome outcome = session.guess(answer);
        JSONObject p = new JSONObject()
                .put("correct", outcome.correct)
                .put("points", outcome.points)
                .put("score", session.score())
                .put("found", session.found())
                .put("needed", GameSession.NEEDED)
                .put("remainingSeconds", session.remainingSeconds());
        if (outcome.correct) {
            p.put("character", outcome.revealed.getName());
            p.put("image", ImageUtil.toJson(outcome.revealed.getImageFile(), outcome.revealed.getImageBytes()));
            p.put("message", "¡Correcto! Era " + outcome.revealed.getName() + " (+" + outcome.points + " puntos)");
        } else {
            p.put("worth", session.worth());
            p.put("message", "Incorrecto, sigue intentando");
        }
        send(Protocol.message(Protocol.RESULT, p));

        if (outcome.finished) {
            endGame();
        } else if (outcome.correct) {
            sendQuestion();
        }
    }

    private void handleMore() throws IOException, ProtocolException {
        String phrase = session.more();
        send(Protocol.message(Protocol.HINT, new JSONObject()
                .put("hint", session.hintsShown())
                .put("totalHints", GameCharacter.PHRASES)
                .put("phrase", phrase)
                .put("image", clueImage())
                .put("worth", session.worth())
                .put("remainingSeconds", session.remainingSeconds())));
    }

    /** Imagen del personaje actual, más nítida cuanto más pistas se hayan pedido. El nombre no delata la respuesta. */
    private JSONObject clueImage() {
        int hint = session.hintsShown();
        return ImageUtil.toJson("clue-" + hint + ".png", session.current().getClueImage(hint - 1));
    }

    /** Cierra la partida (ya marcada como terminada en la sesión), guarda el puntaje y pregunta si sigue. */
    private void endGame() throws IOException {
        boolean won = session.isWon();
        int elapsed = session.elapsedSeconds();
        int rank = leaderboard.add(Leaderboard.Entry.now(playerName, session.score(), won, session.found(), elapsed));

        JSONObject p = new JSONObject()
                .put("won", won)
                .put("reason", session.reason())
                .put("score", session.score())
                .put("timeBonus", session.timeBonus())
                .put("found", session.found())
                .put("needed", GameSession.NEEDED)
                .put("elapsedSeconds", elapsed)
                .put("rank", rank)
                .put("leaderboard", leaderboard.topJson(LEADERBOARD_SIZE));
        if (won) {
            p.put("message", "¡Felicidades, " + playerName + "! Adivinaste los " + GameSession.NEEDED
                    + " personajes. Puntaje: " + session.score());
            p.put("image", ImageUtil.toJson(CharacterRepository.CONGRATS_FILE, repository.congratsImage()));
        } else {
            p.put("message", "Se acabó el tiempo. Adivinaste " + session.found() + " de " + GameSession.NEEDED
                    + ". Puntaje: " + session.score());
            p.put("answer", session.current() == null ? JSONObject.NULL : session.current().getName());
            p.put("image", ImageUtil.toJson(CharacterRepository.DEFEAT_FILE, repository.defeatImage()));
        }
        send(Protocol.message(Protocol.GAME_OVER, p));
        Log.info("[%s] %s terminó: %s, %d puntos", peer, playerName, won ? "VICTORIA" : "DERROTA", session.score());

        state = State.AWAIT_CONTINUE;
        send(Protocol.message(Protocol.CONTINUE_PROMPT, new JSONObject()
                .put("message", "¿Quieres jugar otra vez? Responde con {\"continue\": true} o {\"continue\": false}")));
    }

    // ------------------------------------------------------------------ mensajes

    private JSONObject welcome() {
        return Protocol.message(Protocol.WELCOME, new JSONObject()
                .put("message", "¡Hola, " + playerName + "! Adivina el personaje a partir de su imagen y sus frases.")
                .put("timeLimitSeconds", GameSession.TIME_LIMIT_SECONDS)
                .put("needed", GameSession.NEEDED)
                .put("totalHints", GameCharacter.PHRASES)
                .put("leaderboard", leaderboard.topJson(LEADERBOARD_SIZE)));
    }

    private void sendQuestion() throws IOException {
        send(Protocol.message(Protocol.QUESTION, new JSONObject()
                .put("round", session.found() + 1)
                .put("needed", GameSession.NEEDED)
                .put("hint", session.hintsShown())
                .put("totalHints", GameCharacter.PHRASES)
                .put("phrase", session.currentPhrase())
                .put("image", clueImage())
                .put("worth", session.worth())
                .put("score", session.score())
                .put("remainingSeconds", session.remainingSeconds())));
    }

    private synchronized void send(JSONObject msg) throws IOException {
        out.write(msg.toString());
        out.write('\n');
        out.flush();
        Log.info("[%s] -> %s", peer, Protocol.type(msg));
    }
}
