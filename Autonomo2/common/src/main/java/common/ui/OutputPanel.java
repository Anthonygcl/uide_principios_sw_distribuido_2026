package common.ui;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Insets;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

/**
 * Panel de texto de solo lectura donde se muestran los mensajes del juego.
 * Se puede llamar desde cualquier hilo: los cambios se pasan al hilo de Swing.
 */
public class OutputPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JTextArea area = new JTextArea();

    public OutputPanel() {
        super(new BorderLayout());
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.DIALOG, Font.PLAIN, 14));
        area.setMargin(new Insets(6, 8, 6, 8));
        add(new JScrollPane(area), BorderLayout.CENTER);
    }

    public void println(String text) {
        run(() -> {
            area.append(text + "\n");
            area.setCaretPosition(area.getDocument().getLength());
        });
    }

    public void clear() {
        run(() -> area.setText(""));
    }

    public String getText() {
        return area.getText();
    }

    private static void run(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }
}
