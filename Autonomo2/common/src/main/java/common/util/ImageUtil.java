package common.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;

import javax.imageio.ImageIO;

import org.json.JSONObject;

/**
 * Utilidades para enviar imágenes dentro de mensajes JSON.
 *
 * Una imagen viaja así dentro del payload:
 * <pre>
 *   "image": { "name": "yoda.png", "format": "png", "encoding": "base64", "data": "iVBORw0KGgo..." }
 * </pre>
 */
public final class ImageUtil {

    private ImageUtil() {
    }

    public static byte[] readFile(Path path) throws IOException {
        return Files.readAllBytes(path);
    }

    /** Arma el objeto JSON de una imagen a partir de sus bytes (el formato sale de la extensión). */
    public static JSONObject toJson(String name, byte[] data) {
        String format = "png";
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            format = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        }
        return toJson(name, format, data);
    }

    public static JSONObject toJson(String name, String format, byte[] data) {
        return new JSONObject()
                .put("name", name)
                .put("format", format)
                .put("encoding", "base64")
                .put("data", Base64.getEncoder().encodeToString(data));
    }

    /** Recupera los bytes de un objeto JSON de imagen. */
    public static byte[] bytesOf(JSONObject image) throws IOException {
        try {
            return Base64.getDecoder().decode(image.getString("data"));
        } catch (IllegalArgumentException | org.json.JSONException e) {
            throw new IOException("Imagen inválida en el mensaje: " + e.getMessage(), e);
        }
    }

    /** Decodifica bytes (PNG, JPEG, GIF...) a una imagen que Swing puede dibujar. */
    public static BufferedImage decode(byte[] bytes) throws IOException {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null) {
            throw new IOException("Los datos recibidos no son una imagen reconocida");
        }
        return img;
    }

    /** Atajo: del objeto JSON de imagen directo a BufferedImage. */
    public static BufferedImage decode(JSONObject image) throws IOException {
        return decode(bytesOf(image));
    }
}
