package common.util;

import java.text.Normalizer;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Registro mínimo por consola: "HH:mm:ss mensaje".
 * Se quitan las tildes del texto porque muchas consolas (sobre todo en Windows) no usan UTF-8
 * y mostrarían símbolos raros; el protocolo JSON sí conserva las tildes.
 */
public final class Log {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Log() {
    }

    public static void info(String format, Object... args) {
        String text = args.length == 0 ? format : String.format(format, args);
        text = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
                .replace("¿", "").replace("¡", "");
        System.out.println(LocalTime.now().format(FMT) + " " + text);
    }
}
