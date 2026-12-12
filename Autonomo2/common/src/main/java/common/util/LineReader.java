package common.util;

import java.io.IOException;
import java.io.Reader;

/**
 * Lector de líneas con tamaño máximo.
 *
 * Se usa en lugar de BufferedReader.readLine() por dos motivos:
 * 1) readLine() no tiene límite: un cliente malicioso podría enviar una línea infinita y agotar la memoria.
 * 2) Si ocurre un SocketTimeoutException a mitad de una línea, aquí el texto parcial no se pierde
 *    y se puede descartar explícitamente con {@link #discardPartial()}.
 */
public final class LineReader {

    /** La línea recibida superó el máximo permitido. */
    public static final class LineTooLongException extends IOException {
        private static final long serialVersionUID = 1L;

        public LineTooLongException(int max) {
            super("La línea supera el máximo de " + max + " caracteres");
        }
    }

    private final Reader in;
    private final int maxLength;
    private final StringBuilder partial = new StringBuilder();

    public LineReader(Reader in, int maxLength) {
        this.in = in;
        this.maxLength = maxLength;
    }

    /** Lee una línea completa; devuelve null cuando el otro extremo cerró la conexión. */
    public String readLine() throws IOException {
        while (true) {
            int c = in.read();
            if (c == -1) {
                return partial.length() == 0 ? null : take();
            }
            if (c == '\n') {
                return take();
            }
            if (c != '\r') {
                partial.append((char) c);
                if (partial.length() > maxLength) {
                    partial.setLength(0);
                    throw new LineTooLongException(maxLength);
                }
            }
        }
    }

    /** Descarta lo leído de una línea incompleta (por ejemplo, después de un timeout). */
    public void discardPartial() {
        partial.setLength(0);
    }

    private String take() {
        String s = partial.toString();
        partial.setLength(0);
        return s;
    }
}
