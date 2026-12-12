package tcp.server;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Un personaje del juego: nombre, alias aceptados como respuesta, 4 frases (pistas) y una imagen.
 * (Se llama GameCharacter para no confundirse con java.lang.Character.)
 */
public final class GameCharacter {

    public static final int PHRASES = 4;

    private final String id;
    private final String name;
    private final List<String> normalizedAnswers = new ArrayList<>();
    private final List<String> phrases;
    private final String imageFile;
    private final byte[] imageBytes;
    private final List<byte[]> clueImages;

    /**
     * @param clueImages una imagen por pista (la 1.ª es la más pixelada y la última la más nítida);
     *                   se envían junto con cada frase para que la imagen también sea una pista
     */
    public GameCharacter(String id, String name, List<String> aliases, List<String> phrases,
                         String imageFile, byte[] imageBytes, List<byte[]> clueImages) {
        if (phrases.size() != PHRASES || clueImages.size() != PHRASES) {
            throw new IllegalArgumentException("El personaje '" + name + "' debe tener exactamente "
                    + PHRASES + " frases e imágenes-pista");
        }
        this.clueImages = Collections.unmodifiableList(new ArrayList<>(clueImages));
        this.id = id;
        this.name = name;
        this.phrases = Collections.unmodifiableList(new ArrayList<>(phrases));
        this.imageFile = imageFile;
        this.imageBytes = imageBytes;
        normalizedAnswers.add(normalize(name));
        for (String alias : aliases) {
            normalizedAnswers.add(normalize(alias));
        }
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public List<String> getPhrases() {
        return phrases;
    }

    public String getPhrase(int index) {
        return phrases.get(index);
    }

    public String getImageFile() {
        return imageFile;
    }

    /** Imagen original, sin pixelar (se revela al acertar). */
    public byte[] getImageBytes() {
        return imageBytes;
    }

    /** Imagen que acompaña a la pista número hintIndex + 1 (0 = la más pixelada). */
    public byte[] getClueImage(int hintIndex) {
        return clueImages.get(hintIndex);
    }

    /** ¿La respuesta del jugador corresponde a este personaje? Ignora mayúsculas, tildes y signos. */
    public boolean matches(String answer) {
        return normalizedAnswers.contains(normalize(answer));
    }

    /** Minúsculas, sin tildes, sin signos y con espacios simples: "  Drácula!! " -> "dracula". */
    static String normalize(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        s = s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return s;
    }
}
