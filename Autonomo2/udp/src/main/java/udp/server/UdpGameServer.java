package udp.server;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.json.JSONObject;

import common.protocol.Protocol;
import common.protocol.ProtocolException;
import common.util.ImageUtil;
import common.util.Log;

/**
 * Servidor UDP reducido: el cliente envía su nombre ("hello") y el servidor responde con una imagen.
 *
 * En UDP no hay conexión: cada datagrama es independiente, puede perderse o llegar desordenado, y no
 * existe el concepto de "cliente conectado". Por eso este servidor atiende cada datagrama por separado
 * y responde a la dirección y puerto de origen. Un datagrama no puede pasar de ~64 KB, así que las
 * imágenes deben ser pequeñas.
 *
 * Uso: UdpGameServer [puerto]      (por defecto 8080)
 */
public class UdpGameServer {

    static final int MAX_DATAGRAM = 65507;      // máximo teórico de datos en un datagrama UDP/IPv4
    static final int MAX_REQUEST = 2048;        // las peticiones del cliente son pequeñas

    private final int port;
    private final List<Path> images;

    public UdpGameServer(int port, List<Path> images) {
        this.port = port;
        this.images = images;
    }

    public void run() throws IOException {
        try (DatagramSocket socket = new DatagramSocket(null)) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
            Log.info("Servidor UDP escuchando en el puerto %d (%d imágenes)", port, images.size());

            byte[] buffer = new byte[MAX_REQUEST + 1]; // un byte de más para detectar mensajes demasiado largos
            while (true) {
                DatagramPacket request = new DatagramPacket(buffer, buffer.length);
                socket.receive(request);
                byte[] reply = handle(request);
                socket.send(new DatagramPacket(reply, reply.length, request.getAddress(), request.getPort()));
            }
        }
    }

    /** Convierte una petición en la respuesta (siempre se responde algo, aunque sea un error). */
    private byte[] handle(DatagramPacket request) {
        String from = request.getAddress().getHostAddress() + ":" + request.getPort();
        try {
            if (request.getLength() > MAX_REQUEST) {
                throw new ProtocolException(Protocol.ERR_MESSAGE_TOO_LONG,
                        "El mensaje supera los " + MAX_REQUEST + " bytes");
            }
            String text = new String(request.getData(), 0, request.getLength(), StandardCharsets.UTF_8);
            JSONObject msg = Protocol.parse(text);
            String type = Protocol.type(msg);
            Log.info("[%s] <- %s", from, type);

            if (!Protocol.HELLO.equals(type)) {
                throw new ProtocolException(Protocol.ERR_UNKNOWN_TYPE,
                        "El servidor UDP solo entiende 'hello' (recibido: '" + type + "')");
            }
            String name = Protocol.requireName(Protocol.payload(msg));
            return imageReply(name, from);
        } catch (ProtocolException e) {
            Log.info("[%s] error %s: %s", from, e.getCode(), e.getMessage());
            return Protocol.error(e.getCode(), e.getMessage()).toString().getBytes(StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Log.info("[%s] error interno: %s", from, e);
            return Protocol.error(Protocol.ERR_SERVER, "Error interno del servidor")
                    .toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    /** Elige una imagen según el nombre (el mismo nombre recibe siempre la misma imagen). */
    private byte[] imageReply(String name, String from) throws IOException, ProtocolException {
        if (images.isEmpty()) {
            throw new ProtocolException(Protocol.ERR_SERVER, "El servidor no tiene imágenes");
        }
        Path file = images.get(Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), images.size()));
        String fileName = file.getFileName().toString();
        JSONObject payload = new JSONObject()
                .put("message", "¡Hola, " + name + "! Tu imagen es: " + fileName)
                .put("image", ImageUtil.toJson(fileName, ImageUtil.readFile(file)));
        byte[] bytes = Protocol.message(Protocol.IMAGE, payload).toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_DATAGRAM) {
            throw new ProtocolException(Protocol.ERR_IMAGE_TOO_LARGE,
                    "La imagen no cabe en un datagrama UDP (" + bytes.length + " > " + MAX_DATAGRAM + " bytes)");
        }
        Log.info("[%s] -> image %s (%d bytes)", from, fileName, bytes.length);
        return bytes;
    }

    /** Imágenes de personajes: todos los .png de la carpeta salvo las de victoria y derrota. */
    static List<Path> listImages(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.png")) {
            for (Path p : ds) {
                String n = p.getFileName().toString();
                if (!n.equals("congratulations.png") && !n.equals("defeat.png")) {
                    out.add(p);
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    public static void main(String[] args) {
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido: '" + args[0] + "' (debe ser un número entre 1 y 65535)");
                System.exit(1);
            }
        }
        Path imgDir = Paths.get(System.getProperty("game.img.dir", "img"));
        try {
            List<Path> images = listImages(imgDir);
            if (images.isEmpty()) {
                System.err.println("No hay imágenes .png en '" + imgDir.toAbsolutePath()
                        + "'. Ejecuta el servidor desde la raíz del proyecto.");
                System.exit(1);
            }
            new UdpGameServer(port, images).run();
        } catch (IOException e) {
            System.err.println("No se pudo iniciar el servidor UDP: " + e.getMessage());
            System.exit(1);
        }
    }
}
