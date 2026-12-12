package common.protocol;

/**
 * Error de protocolo: el mensaje recibido no cumple el formato esperado.
 * Lleva un código (ver las constantes ERR_* de {@link Protocol}) y un texto para el usuario.
 * El servidor lo convierte en un mensaje JSON de tipo "error".
 */
public class ProtocolException extends Exception {

    private final String code;

    public ProtocolException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
