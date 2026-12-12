package common.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Ventana del cliente (compartida por TCP y UDP).
 *
 * Tiene tres zonas: una imagen (PicturePanel), un área de mensajes (OutputPanel) y una barra
 * inferior con un campo de texto y botones. Los botones cambian según el "modo":
 * <ul>
 *   <li>NAME: pedir el nombre del jugador (botón "Entrar")</li>
 *   <li>PLAYING: guess / more / next</li>
 *   <li>CONTINUE: responder si se quiere jugar otra vez</li>
 *   <li>OFF: sin acciones (esperando al servidor o desconectado)</li>
 * </ul>
 * La ventana no sabe nada de sockets: avisa de lo que hace el usuario mediante {@link Listener}.
 * Todos los métodos públicos se pueden llamar desde cualquier hilo.
 */
public class ClientGui extends JFrame {

    private static final long serialVersionUID = 1L;

    public enum Mode { NAME, PLAYING, CONTINUE, OFF }

    /** Eventos que genera el usuario. */
    public interface Listener {
        void onName(String name);

        void onGuess(String text);

        void onMore();

        void onNext();

        void onContinue(boolean again);

        void onClose();
    }

    private static final String CARD_NAME = "name";
    private static final String CARD_PLAY = "play";
    private static final String CARD_CONTINUE = "continue";
    private static final String CARD_OFF = "off";

    private final PicturePanel picture = new PicturePanel();
    private final OutputPanel output = new OutputPanel();
    private final JTextField input = new JTextField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel timerLabel = new JLabel(" ", SwingConstants.RIGHT);
    private final CardLayout cards = new CardLayout();
    private final JPanel buttonPanel = new JPanel(cards);
    private final JButton nameButton = new JButton("Entrar");
    private final JButton guessButton = new JButton("Adivinar (guess)");
    private final JButton moreButton = new JButton("Otra pista (more)");
    private final JButton nextButton = new JButton("Otro personaje (next)");
    private final JButton yesButton = new JButton("Sí, jugar otra vez");
    private final JButton noButton = new JButton("No, salir");
    private final Timer countdown;
    private Timer imageTimer; // cambio de imagen pendiente (solo se toca desde el hilo de Swing)

    private volatile Listener listener;
    private volatile Mode mode = Mode.OFF;
    private long deadlineMillis;

    public ClientGui(String title) {
        super(title);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        ((JPanel) getContentPane()).setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        // Barra superior: estado a la izquierda, cuenta atrás a la derecha
        JPanel top = new JPanel(new BorderLayout());
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD, 14f));
        timerLabel.setFont(timerLabel.getFont().deriveFont(Font.BOLD, 16f));
        top.add(statusLabel, BorderLayout.CENTER);
        top.add(timerLabel, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        // Centro: imagen + mensajes
        // El borde con título va en un panel claro que envuelve a la imagen (si no, el título se pierde en el fondo oscuro)
        JPanel pictureBox = new JPanel(new BorderLayout());
        pictureBox.setBorder(BorderFactory.createTitledBorder("Personaje"));
        pictureBox.add(picture, BorderLayout.CENTER);
        output.setBorder(BorderFactory.createTitledBorder("Juego"));
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.add(pictureBox, BorderLayout.WEST);
        center.add(output, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        // Parte inferior: campo de texto + botones según el modo
        buttonPanel.add(wrap(nameButton), CARD_NAME);
        buttonPanel.add(wrap(guessButton, moreButton, nextButton), CARD_PLAY);
        buttonPanel.add(wrap(yesButton, noButton), CARD_CONTINUE);
        JLabel off = new JLabel(" ", SwingConstants.CENTER);
        off.setForeground(Color.GRAY);
        JPanel offPanel = new JPanel(new BorderLayout());
        offPanel.add(off, BorderLayout.CENTER);
        buttonPanel.add(offPanel, CARD_OFF);

        JPanel bottom = new JPanel(new BorderLayout(8, 8));
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(buttonPanel, BorderLayout.EAST);
        input.setFont(input.getFont().deriveFont(15f));
        add(bottom, BorderLayout.SOUTH);

        // Acciones
        input.addActionListener(e -> primaryAction());
        nameButton.addActionListener(e -> submitName());
        guessButton.addActionListener(e -> submitGuess());
        moreButton.addActionListener(e -> {
            Listener l = listener;
            if (l != null) {
                l.onMore();
            }
        });
        nextButton.addActionListener(e -> {
            Listener l = listener;
            if (l != null) {
                l.onNext();
            }
        });
        yesButton.addActionListener(e -> {
            Listener l = listener;
            if (l != null) {
                l.onContinue(true);
            }
        });
        noButton.addActionListener(e -> {
            Listener l = listener;
            if (l != null) {
                l.onContinue(false);
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                Listener l = listener;
                if (l != null) {
                    l.onClose();
                }
            }
        });

        countdown = new Timer(250, e -> updateTimer());
        setMode(Mode.OFF);
        setMinimumSize(new Dimension(760, 460));
        setSize(920, 560);
        setLocationRelativeTo(null);
    }

    private static JPanel wrap(JButton... buttons) {
        JPanel p = new JPanel(new GridLayout(1, buttons.length, 6, 0));
        for (JButton b : buttons) {
            p.add(b);
        }
        JPanel flow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        flow.add(p);
        return flow;
    }

    // ------------------------------------------------------------------ eventos del usuario

    private void primaryAction() {
        if (mode == Mode.NAME) {
            submitName();
        } else if (mode == Mode.PLAYING) {
            submitGuess();
        }
    }

    private void submitName() {
        String text = input.getText().trim();
        if (text.isEmpty()) {
            println("Escribe un nombre antes de continuar.");
            return;
        }
        Listener l = listener;
        if (l != null) {
            l.onName(text);
        }
    }

    private void submitGuess() {
        String text = input.getText().trim();
        input.setText("");
        Listener l = listener;
        if (l != null) {
            l.onGuess(text);
        }
    }

    // ------------------------------------------------------------------ API pública (cualquier hilo)

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setMode(Mode newMode) {
        ui(() -> {
            mode = newMode;
            switch (newMode) {
                case NAME:
                    cards.show(buttonPanel, CARD_NAME);
                    input.setEnabled(true);
                    input.requestFocusInWindow();
                    break;
                case PLAYING:
                    cards.show(buttonPanel, CARD_PLAY);
                    input.setEnabled(true);
                    input.requestFocusInWindow();
                    break;
                case CONTINUE:
                    cards.show(buttonPanel, CARD_CONTINUE);
                    input.setEnabled(false);
                    break;
                default:
                    cards.show(buttonPanel, CARD_OFF);
                    input.setEnabled(false);
                    break;
            }
        });
    }

    public Mode getMode() {
        return mode;
    }

    public void setNameButtonText(String text) {
        ui(() -> nameButton.setText(text));
    }

    public void println(String text) {
        output.println(text);
    }

    public void clearOutput() {
        output.clear();
    }

    public void setImage(BufferedImage image) {
        showImage(image, null, 0);
    }

    public void setCaption(String caption) {
        picture.setCaption(caption);
    }

    /**
     * Muestra una imagen con su pie de foto, opcionalmente tras una espera. Sirve para que la imagen
     * revelada al acertar se pueda ver un momento antes de que llegue la del siguiente personaje.
     * Un cambio nuevo cancela el que estuviera pendiente.
     * @param caption pie de foto (null = dejar el actual)
     */
    public void showImage(BufferedImage image, String caption, int delayMillis) {
        ui(() -> {
            if (imageTimer != null) {
                imageTimer.stop();
                imageTimer = null;
            }
            Runnable apply = () -> {
                picture.setImage(image);
                if (caption != null) {
                    picture.setCaption(caption);
                }
            };
            if (delayMillis <= 0) {
                apply.run();
            } else {
                imageTimer = new Timer(delayMillis, e -> apply.run());
                imageTimer.setRepeats(false);
                imageTimer.start();
            }
        });
    }

    public void setStatus(String text) {
        ui(() -> statusLabel.setText(text));
    }

    /** Empieza una cuenta atrás local (el servidor es quien manda; se resincroniza con cada mensaje). */
    public void startCountdown(int seconds) {
        ui(() -> {
            deadlineMillis = System.currentTimeMillis() + seconds * 1000L;
            countdown.start();
            updateTimer();
        });
    }

    public void stopCountdown() {
        ui(() -> {
            countdown.stop();
            timerLabel.setText(" ");
        });
    }

    public String getOutputText() {
        return output.getText();
    }

    public PicturePanel getPicturePanel() {
        return picture;
    }

    // ------------------------------------------------------------------ internos

    private void updateTimer() {
        long remaining = deadlineMillis - System.currentTimeMillis();
        int seconds = (int) Math.max(0, Math.ceil(remaining / 1000.0));
        timerLabel.setText("Tiempo: " + seconds + " s");
        timerLabel.setForeground(seconds <= 10 ? new Color(0xc0, 0x20, 0x20) : Color.DARK_GRAY);
        if (remaining <= 0) {
            countdown.stop();
        }
    }

    private static void ui(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }
}
