package tcp.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Carga los personajes desde characters.json (dentro del jar) y sus imágenes desde la carpeta img/.
 * También carga las imágenes de felicitación y derrota.
 */
public final class CharacterRepository {

    public static final String CONGRATS_FILE = "congratulations.png";
    public static final String DEFEAT_FILE = "defeat.png";

    /** Celdas por lado de la cuadrícula de pixelado en cada pista (1.ª pista = muy pixelada). */
    static final int[] CLUE_BLOCKS = {6, 12, 24, 48};

    private final List<GameCharacter> characters;
    private final byte[] congratsImage;
    private final byte[] defeatImage;

    private CharacterRepository(List<GameCharacter> characters, byte[] congratsImage, byte[] defeatImage) {
        this.characters = Collections.unmodifiableList(characters);
        this.congratsImage = congratsImage;
        this.defeatImage = defeatImage;
    }

    public static CharacterRepository load(Path imgDir) throws IOException {
        String json;
        try (InputStream in = CharacterRepository.class.getResourceAsStream("/characters.json")) {
            if (in == null) {
                throw new IOException("No se encontró characters.json dentro de la aplicación");
            }
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        List<GameCharacter> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                List<String> aliases = toList(o.getJSONArray("aliases"));
                List<String> phrases = toList(o.getJSONArray("phrases"));
                String imageFile = o.getString("image");
                byte[] image = readImage(imgDir, imageFile);
                List<byte[]> clues = new ArrayList<>();
                for (int blocks : CLUE_BLOCKS) {
                    clues.add(ImageEffects.pixelate(image, blocks));
                }
                list.add(new GameCharacter(o.getString("id"), o.getString("name"), aliases, phrases,
                        imageFile, image, clues));
            }
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("characters.json inválido: " + e.getMessage(), e);
        }
        if (list.size() < GameSession.NEEDED) {
            throw new IOException("Se necesitan al menos " + GameSession.NEEDED + " personajes");
        }
        return new CharacterRepository(list, readImage(imgDir, CONGRATS_FILE), readImage(imgDir, DEFEAT_FILE));
    }

    private static byte[] readImage(Path imgDir, String file) throws IOException {
        try {
            return Files.readAllBytes(imgDir.resolve(file));
        } catch (NoSuchFileException e) {
            throw new IOException("No se encontró la imagen '" + file + "' en la carpeta '"
                    + imgDir.toAbsolutePath() + "'. Ejecuta el servidor desde la raíz del proyecto "
                    + "o indica la carpeta con -Pimg=ruta", e);
        }
    }

    private static List<String> toList(JSONArray array) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            out.add(array.getString(i));
        }
        return out;
    }

    public List<GameCharacter> all() {
        return characters;
    }

    public byte[] congratsImage() {
        return congratsImage;
    }

    public byte[] defeatImage() {
        return defeatImage;
    }
}
