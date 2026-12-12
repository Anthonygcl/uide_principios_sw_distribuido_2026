package common.protocol;

import java.util.regex.Pattern;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Definición del protocolo JSON compartido por las versiones TCP y UDP.
 *
 * Todo mensaje tiene la forma:
 * <pre>
 *   { "type": "<tipo>", "payload": { ...campos propios del tipo... } }
 * </pre>
 * En TCP cada mensaje viaja en una sola línea terminada en '\n' (JSON Lines).
 * En UDP cada mensaje viaja en un datagrama.
 */
public final class Protocol {

    private Protocol() {
    }

    public static final String DEFAULT_HOST = "localhost";
    public static final int DEFAULT_PORT = 8080;

    // ---- Tipos de mensaje: cliente -> servidor ----
    public static final String HELLO = "hello";         // presentarse con un nombre
    public static final String GUESS = "guess";         // intentar adivinar el personaje
    public static final String MORE = "more";           // pedir otra pista del mismo personaje
    public static final String NEXT = "next";           // pasar a otro personaje
    public static final String CONTINUE = "continue";   // responder si se quiere jugar otra vez
    public static final String QUIT = "quit";           // terminar la conexión

    // ---- Tipos de mensaje: servidor -> cliente ----
    public static final String WELCOME = "welcome";                   // bienvenida + reglas + marcador
    public static final String QUESTION = "question";                 // nuevo personaje: imagen + frase
    public static final String HINT = "hint";                         // otra frase del mismo personaje
    public static final String RESULT = "result";                     // resultado de un intento
    public static final String GAME_OVER = "game_over";               // fin de partida: victoria o derrota
    public static final String CONTINUE_PROMPT = "continue_prompt";   // ¿quieres jugar otra vez?
    public static final String BYE = "bye";                           // el servidor cierra la conexión
    public static final String IMAGE = "image";                       // respuesta UDP con imagen
    public static final String ERROR = "error";                       // cualquier error de protocolo o de uso

    // ---- Códigos de error ----
    public static final String ERR_BAD_JSON = "BAD_JSON";                     // no es JSON válido
    public static final String ERR_MISSING_FIELD = "MISSING_FIELD";           // falta un campo obligatorio
    public static final String ERR_INVALID_FIELD = "INVALID_FIELD";           // campo con tipo o valor inválido
    public static final String ERR_UNKNOWN_TYPE = "UNKNOWN_TYPE";             // comando que no existe
    public static final String ERR_INVALID_STATE = "INVALID_STATE";           // comando válido pero fuera de momento
    public static final String ERR_NO_MORE_HINTS = "NO_MORE_HINTS";           // ya se mostraron las 4 pistas
    public static final String ERR_NO_MORE_CHARACTERS = "NO_MORE_CHARACTERS"; // no hay otro personaje disponible
    public static final String ERR_MESSAGE_TOO_LONG = "MESSAGE_TOO_LONG";     // mensaje demasiado largo
    public static final String ERR_IMAGE_TOO_LARGE = "IMAGE_TOO_LARGE";       // la imagen no cabe en un datagrama UDP
    public static final String ERR_SERVER_BUSY = "SERVER_BUSY";               // demasiados clientes conectados
    public static final String ERR_SERVER = "SERVER_ERROR";                   // fallo interno del servidor

    /** Nombre de jugador: 1 a 20 caracteres; letras, números, espacio, '_', '.' y '-'. */
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L}\\p{N}][\\p{L}\\p{N} _.\\-]{0,19}$");

    // ------------------------------------------------------------------ construcción

    public static JSONObject message(String type, JSONObject payload) {
        JSONObject m = new JSONObject();
        m.put("type", type);
        m.put("payload", payload == null ? new JSONObject() : payload);
        return m;
    }

    public static JSONObject message(String type) {
        return message(type, new JSONObject());
    }

    public static JSONObject error(String code, String text) {
        return message(ERROR, new JSONObject().put("code", code).put("message", text));
    }

    // ------------------------------------------------------------------ lectura y validación

    /** Convierte una línea de texto en un mensaje, validando "type" y "payload". */
    public static JSONObject parse(String line) throws ProtocolException {
        JSONObject msg;
        try {
            msg = new JSONObject(line);
        } catch (JSONException e) {
            throw new ProtocolException(ERR_BAD_JSON, "El mensaje no es un JSON válido: " + e.getMessage());
        }
        Object type = msg.opt("type");
        if (!(type instanceof String) || ((String) type).isEmpty()) {
            throw new ProtocolException(ERR_MISSING_FIELD, "Falta el campo 'type' (texto no vacío)");
        }
        Object payload = msg.opt("payload");
        if (payload != null && !(payload instanceof JSONObject)) {
            throw new ProtocolException(ERR_INVALID_FIELD, "El campo 'payload' debe ser un objeto JSON");
        }
        return msg;
    }

    public static String type(JSONObject msg) {
        return msg.getString("type");
    }

    /** Devuelve el payload del mensaje (un objeto vacío si no vino). */
    public static JSONObject payload(JSONObject msg) {
        JSONObject p = msg.optJSONObject("payload");
        return p == null ? new JSONObject() : p;
    }

    /** Campo de texto obligatorio, no vacío y de a lo sumo maxLength caracteres. */
    public static String requireString(JSONObject payload, String key, int maxLength) throws ProtocolException {
        Object v = payload.opt(key);
        if (v == null || v == JSONObject.NULL) {
            throw new ProtocolException(ERR_MISSING_FIELD, "Falta el campo '" + key + "'");
        }
        if (!(v instanceof String)) {
            throw new ProtocolException(ERR_INVALID_FIELD, "El campo '" + key + "' debe ser un texto");
        }
        String s = (String) v;
        if (s.trim().isEmpty()) {
            throw new ProtocolException(ERR_INVALID_FIELD, "El campo '" + key + "' no puede estar vacío");
        }
        if (s.length() > maxLength) {
            throw new ProtocolException(ERR_INVALID_FIELD,
                    "El campo '" + key + "' supera los " + maxLength + " caracteres");
        }
        return s;
    }

    /** Campo booleano obligatorio (true o false, sin comillas). */
    public static boolean requireBoolean(JSONObject payload, String key) throws ProtocolException {
        Object v = payload.opt(key);
        if (v == null || v == JSONObject.NULL) {
            throw new ProtocolException(ERR_MISSING_FIELD, "Falta el campo '" + key + "'");
        }
        if (!(v instanceof Boolean)) {
            throw new ProtocolException(ERR_INVALID_FIELD, "El campo '" + key + "' debe ser true o false");
        }
        return (Boolean) v;
    }

    /** Campo "name" del payload, validado con las reglas de nombre de jugador. */
    public static String requireName(JSONObject payload) throws ProtocolException {
        String name = requireString(payload, "name", 60).trim();
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new ProtocolException(ERR_INVALID_FIELD,
                    "El nombre debe tener de 1 a 20 caracteres: letras, números, espacio, '_', '.' o '-'");
        }
        return name;
    }
}
