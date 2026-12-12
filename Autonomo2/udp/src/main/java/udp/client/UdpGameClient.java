package udp.client;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.SwingUtilities;

import org.json.JSONObject;

import common.protocol.Protocol;
import common.protocol.ProtocolException;
import common.ui.ClientGui;
import common.util.ImageUtil;

/**
 * Cliente UDP reducido: envía el nombre al servidor y muestra la imagen que responde.
 *
 * UDP no garantiza la entrega: si no llega respuesta en 2 segundos se reintenta (hasta 3 veces).
 * Uso: UdpGameClient [host] [puerto]     (por defecto localhost 8080)
 */
public class UdpGameClient implements ClientGui.Listener {

    private static final int TIMEOUT_MS = 2000;
    private static final int ATTEMPTS = 3;
    private static final int MAX_DATAGRAM = 65507;

    private final String host;
    private final int port;
    private final ClientGui gui;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "udp-worker");
        t.setDaemon(true);
        return t;
    });

    public UdpGameClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.gui = new ClientGui("Adivina el personaje (UDP) — " + host + ":" + port);
        gui.setListener(this);
        gui.setNameButtonText("Enviar nombre");
        gui.setStatus("UDP: sin conexión (cada mensaje es independiente)");
        gui.println("Servidor UDP: " + host + ":" + port);
        gui.println("Escribe tu nombre y pulsa «Enviar nombre»: el servidor te responderá con una imagen.");
        gui.setMode(ClientGui.Mode.NAME);
    }

    public ClientGui gui() {
        return gui;
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : Protocol.DEFAULT_HOST;
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido: '" + args[1] + "' (debe ser un número entre 1 y 65535)");
                System.exit(1);
            }
        }
        final String h = host;
        final int p = port;
        SwingUtilities.invokeLater(() -> new UdpGameClient(h, p).gui.setVisible(true));
    }

    @Override
    public void onName(String name) {
        gui.setMode(ClientGui.Mode.OFF);
        worker.execute(() -> {
            try {
                exchange(name);
            } finally {
                gui.setMode(ClientGui.Mode.NAME);
            }
        });
    }

    /** Envía "hello" y espera la respuesta, reintentando si el datagrama se pierde. */
    private void exchange(String name) {
        byte[] data = Protocol.message(Protocol.HELLO, new JSONObject().put("name", name))
                .toString().getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            InetAddress address = InetAddress.getByName(host);
            byte[] buffer = new byte[MAX_DATAGRAM];

            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                gui.setStatus("Enviando a " + host + ":" + port + " (intento " + attempt + "/" + ATTEMPTS + ")");
                socket.send(new DatagramPacket(data, data.length, address, port));
                try {
                    DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
                    socket.receive(reply);
                    show(new String(reply.getData(), 0, reply.getLength(), StandardCharsets.UTF_8));
                    return;
                } catch (SocketTimeoutException e) {
                    gui.println("Sin respuesta (intento " + attempt + "/" + ATTEMPTS + ")");
                }
            }
            gui.println("El servidor no respondió. ¿Está encendido y es el puerto correcto?");
            gui.setStatus("Sin respuesta del servidor");
        } catch (IOException e) {
            gui.println("Error de red: " + e.getMessage());
            gui.setStatus("Error de red");
        }
    }

    private void show(String text) {
        try {
            JSONObject msg = Protocol.parse(text);
            JSONObject p = Protocol.payload(msg);
            switch (Protocol.type(msg)) {
                case Protocol.IMAGE:
                    gui.println(p.optString("message"));
                    JSONObject img = p.getJSONObject("image");
                    gui.setImage(ImageUtil.decode(img));
                    gui.setCaption(img.optString("name"));
                    gui.setStatus("Imagen recibida");
                    break;
                case Protocol.ERROR:
                    gui.println("⚠ Error [" + p.optString("code") + "]: " + p.optString("message"));
                    gui.setStatus("El servidor devolvió un error");
                    break;
                default:
                    gui.println("Respuesta inesperada: " + msg);
            }
        } catch (ProtocolException | IOException | RuntimeException e) {
            gui.println("Respuesta inválida del servidor: " + e.getMessage());
        }
    }

    // El cliente UDP solo usa el nombre; el resto de eventos del juego completo no aplican aquí.
    @Override
    public void onGuess(String text) {
        // no aplica en UDP
    }

    @Override
    public void onMore() {
        // no aplica en UDP
    }

    @Override
    public void onNext() {
        // no aplica en UDP
    }

    @Override
    public void onContinue(boolean again) {
        // no aplica en UDP
    }

    @Override
    public void onClose() {
        worker.shutdownNow();
    }
}
