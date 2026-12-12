package tcp.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.LongSupplier;

import common.protocol.Protocol;
import common.protocol.ProtocolException;

/**
 * Reglas de UNA partida, sin sockets ni JSON (así se puede probar sola).
 *
 * <ul>
 *   <li>Hay que adivinar {@link #NEEDED} personajes distintos antes de que pasen 60 segundos.</li>
 *   <li>Cada personaje tiene 4 frases: se ve la primera y con "more" se piden las demás.</li>
 *   <li>Puntos por personaje = 100 - 20 por cada respuesta equivocada - 10 por cada pista extra
 *       (mínimo 10): cuantos más intentos, menos puntos.</li>
 *   <li>Si se gana se suma 1 punto por cada segundo que sobró.</li>
 * </ul>
 * El reloj es inyectable (LongSupplier) para poder simular el paso del tiempo.
 */
public class GameSession {

    public static final int NEEDED = 3;
    public static final int TIME_LIMIT_SECONDS = 60;
    public static final int MAX_POINTS = 100;
    public static final int MIN_POINTS = 10;
    public static final int PENALTY_WRONG = 20;
    public static final int PENALTY_HINT = 10;

    public static final String REASON_COMPLETED = "completed";
    public static final String REASON_TIMEOUT = "timeout";

    /** Resultado de un intento de adivinar. */
    public static final class GuessOutcome {
        public final boolean correct;
        public final int points;
        public final GameCharacter revealed; // el personaje acertado (null si falló)
        public final boolean finished;       // true si con este acierto se ganó la partida

        GuessOutcome(boolean correct, int points, GameCharacter revealed, boolean finished) {
            this.correct = correct;
            this.points = points;
            this.revealed = revealed;
            this.finished = finished;
        }
    }

    private final List<GameCharacter> characters;
    private final Random random;
    private final LongSupplier clock;
    private final long timeLimitMillis;

    private final Set<String> foundIds = new HashSet<>();
    private final Set<String> seenIds = new HashSet<>();

    private GameCharacter current;
    private int hintsShown;
    private int wrongGuesses;
    private int found;
    private int score;
    private int timeBonus;
    private long startMillis;
    private long endMillis;
    private boolean over;
    private boolean won;
    private String reason;

    public GameSession(List<GameCharacter> characters, Random random, LongSupplier clock, long timeLimitMillis) {
        if (characters.size() < NEEDED) {
            throw new IllegalArgumentException("Se necesitan al menos " + NEEDED + " personajes");
        }
        this.characters = characters;
        this.random = random;
        this.clock = clock;
        this.timeLimitMillis = timeLimitMillis;
    }

    /** Arranca el reloj y elige el primer personaje. */
    public void start() throws ProtocolException {
        startMillis = clock.getAsLong();
        current = pickNext();
        hintsShown = 1;
        wrongGuesses = 0;
    }

    // ------------------------------------------------------------------ tiempo

    public long remainingMillis() {
        long end = over ? endMillis : clock.getAsLong();
        return Math.max(0, timeLimitMillis - (end - startMillis));
    }

    public int remainingSeconds() {
        return (int) Math.ceil(remainingMillis() / 1000.0);
    }

    public int elapsedSeconds() {
        long end = over ? endMillis : clock.getAsLong();
        return (int) Math.min(timeLimitMillis, end - startMillis) / 1000;
    }

    /**
     * Si el tiempo se acabó y la partida seguía abierta, la cierra como derrota.
     * @return true solo en el momento en que se detecta el fin por tiempo
     */
    public boolean checkExpired() {
        if (over || remainingMillis() > 0) {
            return false;
        }
        finish(false, REASON_TIMEOUT);
        return true;
    }

    // ------------------------------------------------------------------ acciones del jugador

    public GuessOutcome guess(String answer) throws ProtocolException {
        requireOpen();
        if (!current.matches(answer)) {
            wrongGuesses++;
            return new GuessOutcome(false, 0, null, false);
        }
        int points = worth();
        GameCharacter guessed = current;
        score += points;
        found++;
        foundIds.add(guessed.getId());
        if (found >= NEEDED) {
            finish(true, REASON_COMPLETED);
            return new GuessOutcome(true, points, guessed, true);
        }
        current = pickNext();
        hintsShown = 1;
        wrongGuesses = 0;
        return new GuessOutcome(true, points, guessed, false);
    }

    /** Otra frase del mismo personaje. */
    public String more() throws ProtocolException {
        requireOpen();
        if (hintsShown >= GameCharacter.PHRASES) {
            throw new ProtocolException(Protocol.ERR_NO_MORE_HINTS,
                    "Ya viste las " + GameCharacter.PHRASES + " frases de este personaje");
        }
        hintsShown++;
        return currentPhrase();
    }

    /** Pasa a otro personaje (el actual se descarta sin puntos y puede volver a salir más tarde). */
    public void next() throws ProtocolException {
        requireOpen();
        current = pickNext();
        hintsShown = 1;
        wrongGuesses = 0;
    }

    // ------------------------------------------------------------------ consultas

    public String currentPhrase() {
        return current.getPhrase(hintsShown - 1);
    }

    public GameCharacter current() {
        return current;
    }

    public int hintsShown() {
        return hintsShown;
    }

    /** Puntos que daría acertar el personaje actual en este momento. */
    public int worth() {
        int points = MAX_POINTS - PENALTY_WRONG * wrongGuesses - PENALTY_HINT * (hintsShown - 1);
        return Math.max(MIN_POINTS, points);
    }

    public int found() {
        return found;
    }

    public int score() {
        return score;
    }

    public int timeBonus() {
        return timeBonus;
    }

    public boolean isOver() {
        return over;
    }

    public boolean isWon() {
        return won;
    }

    public String reason() {
        return reason;
    }

    // ------------------------------------------------------------------ internos

    private void requireOpen() throws ProtocolException {
        if (over) {
            throw new ProtocolException(Protocol.ERR_INVALID_STATE, "La partida ya terminó");
        }
    }

    private void finish(boolean win, String why) {
        endMillis = clock.getAsLong();
        over = true;
        won = win;
        reason = why;
        if (win) {
            timeBonus = (int) (remainingMillis() / 1000);
            score += timeBonus;
        }
    }

    /** Elige al azar un personaje no acertado y distinto del actual; prefiere los que aún no salieron. */
    private GameCharacter pickNext() throws ProtocolException {
        List<GameCharacter> candidates = new ArrayList<>();
        List<GameCharacter> unseen = new ArrayList<>();
        for (GameCharacter c : characters) {
            if (foundIds.contains(c.getId()) || c == current) {
                continue;
            }
            candidates.add(c);
            if (!seenIds.contains(c.getId())) {
                unseen.add(c);
            }
        }
        if (candidates.isEmpty()) {
            throw new ProtocolException(Protocol.ERR_NO_MORE_CHARACTERS, "No hay otro personaje disponible");
        }
        List<GameCharacter> pool = unseen.isEmpty() ? candidates : unseen;
        GameCharacter chosen = pool.get(random.nextInt(pool.size()));
        seenIds.add(chosen.getId());
        return chosen;
    }
}
