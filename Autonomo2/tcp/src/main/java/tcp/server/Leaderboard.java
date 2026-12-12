package tcp.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import common.util.Log;

/**
 * Tabla de posiciones compartida por todos los clientes.
 *
 * Vive en memoria y, si se le da un archivo, también se guarda en disco (JSON) cada vez que
 * termina una partida y se vuelve a cargar al arrancar el servidor (persistencia).
 * Todos los métodos son synchronized porque varios clientes (hilos) la usan a la vez.
 */
public final class Leaderboard {

    public static final int MAX_ENTRIES = 100;

    /** Resultado de una partida terminada. Inmutable. */
    public static final class Entry {
        private final String name;
        private final int score;
        private final boolean won;
        private final int found;
        private final int seconds;
        private final String date;

        public Entry(String name, int score, boolean won, int found, int seconds, String date) {
            this.name = name;
            this.score = score;
            this.won = won;
            this.found = found;
            this.seconds = seconds;
            this.date = date;
        }

        public static Entry now(String name, int score, boolean won, int found, int seconds) {
            return new Entry(name, score, won, found, seconds, LocalDateTime.now().withNano(0).toString());
        }

        public String getName() {
            return name;
        }

        public int getScore() {
            return score;
        }

        public boolean isWon() {
            return won;
        }

        public int getFound() {
            return found;
        }

        public int getSeconds() {
            return seconds;
        }

        public String getDate() {
            return date;
        }

        JSONObject toJson() {
            return new JSONObject().put("name", name).put("score", score).put("won", won)
                    .put("found", found).put("seconds", seconds).put("date", date);
        }

        static Entry fromJson(JSONObject o) {
            return new Entry(o.getString("name"), o.getInt("score"), o.getBoolean("won"),
                    o.getInt("found"), o.getInt("seconds"), o.getString("date"));
        }
    }

    // Mayor puntaje primero; a igualdad, quien ganó; a igualdad, quien tardó menos.
    private static final Comparator<Entry> ORDER = Comparator
            .comparingInt(Entry::getScore).reversed()
            .thenComparing(Comparator.comparing(Entry::isWon).reversed())
            .thenComparingInt(Entry::getSeconds);

    private final List<Entry> entries = new ArrayList<>();
    private final Path file;

    /** @param file archivo donde guardar el marcador, o null para tenerlo solo en memoria */
    public Leaderboard(Path file) {
        this.file = file;
        load();
    }

    private void load() {
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JSONArray array = new JSONObject(text).getJSONArray("entries");
            for (int i = 0; i < array.length(); i++) {
                entries.add(Entry.fromJson(array.getJSONObject(i)));
            }
            entries.sort(ORDER);
            Log.info("Marcador cargado desde %s (%d entradas)", file, entries.size());
        } catch (IOException | JSONException e) {
            entries.clear();
            Log.info("No se pudo leer el marcador (%s): se empieza con uno vacío", e.getMessage());
        }
    }

    /** Registra una partida y devuelve su posición (1 = primero), o 0 si quedó fuera del tope guardado. */
    public synchronized int add(Entry entry) {
        entries.add(entry);
        entries.sort(ORDER);
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
        int rank = entries.indexOf(entry) + 1; // Entry no redefine equals: compara por identidad
        save();
        return rank;
    }

    public synchronized int size() {
        return entries.size();
    }

    /** Las n mejores entradas como arreglo JSON, cada una con su "rank". */
    public synchronized JSONArray topJson(int n) {
        JSONArray array = new JSONArray();
        for (int i = 0; i < Math.min(n, entries.size()); i++) {
            array.put(entries.get(i).toJson().put("rank", i + 1));
        }
        return array;
    }

    private void save() {
        if (file == null) {
            return;
        }
        JSONArray array = new JSONArray();
        for (Entry e : entries) {
            array.put(e.toJson());
        }
        byte[] data = new JSONObject().put("entries", array).toString(2).getBytes(StandardCharsets.UTF_8);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.write(tmp, data);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Log.info("No se pudo guardar el marcador en %s: %s", file, e.getMessage());
        }
    }
}
