package tcp.server;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

/**
 * Efectos sobre imágenes en el servidor.
 *
 * Se usa para enviar la imagen del personaje "pixelada" junto con la primera frase y aclararla con
 * cada pista; así la imagen es una pista más y no regala la respuesta de entrada.
 */
final class ImageEffects {

    private ImageEffects() {
    }

    /**
     * Pixela una imagen: la divide en una cuadrícula de blocks x blocks celdas y pinta cada celda
     * con el color promedio de la zona. Devuelve un PNG del mismo tamaño que el original.
     */
    static byte[] pixelate(byte[] imageBytes, int blocks) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (src == null) {
            throw new IOException("Formato de imagen no reconocido");
        }
        int w = src.getWidth();
        int h = src.getHeight();
        int bw = Math.max(1, Math.min(blocks, w));
        int bh = Math.max(1, Math.min(blocks, h));

        // 1) Color promedio de cada celda
        int[] cells = new int[bw * bh];
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                int x0 = bx * w / bw;
                int x1 = Math.max(x0 + 1, (bx + 1) * w / bw);
                int y0 = by * h / bh;
                int y1 = Math.max(y0 + 1, (by + 1) * h / bh);
                long r = 0;
                long g = 0;
                long b = 0;
                int n = 0;
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        int rgb = src.getRGB(x, y);
                        r += (rgb >> 16) & 0xFF;
                        g += (rgb >> 8) & 0xFF;
                        b += rgb & 0xFF;
                        n++;
                    }
                }
                cells[by * bw + bx] = ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
            }
        }

        // 2) Cada pixel de salida toma el color de su celda
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, cells[(y * bh / h) * bw + (x * bw / w)]);
            }
        }

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bytes);
        return bytes.toByteArray();
    }
}
