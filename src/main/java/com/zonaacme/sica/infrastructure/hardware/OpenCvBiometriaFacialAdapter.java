package com.zonaacme.sica.infrastructure.hardware;

import com.zonaacme.sica.application.port.out.BiometriaFacialPort;
import nu.pattern.OpenCV;
import org.opencv.core.Mat;
import org.opencv.core.MatOfRect;
import org.opencv.core.Rect;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.CascadeClassifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Adaptador de biometría facial basado en OpenCV.
 * Detecta el rostro mediante CascadeClassifier (si el recurso Haar Cascade está disponible)
 * o mediante el recuadro guía central validando presencia/contraste; recorta la región facial,
 * convierte a escala de grises, ecualiza histograma (Imgproc.equalizeHist), redimensiona a 16x16
 * y construye un vector de 256 características normalizado (media cero + norma L2) en formato JSON.
 */
public class OpenCvBiometriaFacialAdapter implements BiometriaFacialPort {

    private static final Logger LOG = LoggerFactory.getLogger(OpenCvBiometriaFacialAdapter.class);
    private static final AtomicBoolean OPENCV_CARGADO = new AtomicBoolean(false);
    public static final int GRID_SIZE = 16;
    public static final int VECTOR_DIMENSION = GRID_SIZE * GRID_SIZE; // 256
    private static final double MIN_STD_DEV_CONTRASTE = 6.0;

    private CascadeClassifier cascadeClassifier;

    public OpenCvBiometriaFacialAdapter() {
        inicializarOpenCvYClasificador();
    }

    private synchronized void inicializarOpenCvYClasificador() {
        if (!OPENCV_CARGADO.get()) {
            try {
                OpenCV.loadLocally();
                OPENCV_CARGADO.set(true);
            } catch (Throwable t) {
                LOG.warn("Aviso al cargar OpenCV en OpenCvBiometriaFacialAdapter: {}", t.getMessage());
            }
        }
        if (OPENCV_CARGADO.get() && cascadeClassifier == null) {
            try (InputStream is = OpenCvBiometriaFacialAdapter.class.getClassLoader()
                    .getResourceAsStream("haarcascade_frontalface_alt.xml")) {
                if (is != null) {
                    Path tempXml = Files.createTempFile("sica_haar_", ".xml");
                    tempXml.toFile().deleteOnExit();
                    Files.copy(is, tempXml, StandardCopyOption.REPLACE_EXISTING);
                    CascadeClassifier classifier = new CascadeClassifier(tempXml.toAbsolutePath().toString());
                    if (!classifier.empty()) {
                        this.cascadeClassifier = classifier;
                    }
                }
            } catch (Throwable ignored) {
                // Utilizará el recuadro guía central validando contraste
            }
        }
    }

    @Override
    public Optional<String> extraerVectorFacialJson(BufferedImage frame) {
        if (frame == null || frame.getWidth() < 32 || frame.getHeight() < 32) {
            return Optional.empty();
        }

        if (OPENCV_CARGADO.get()) {
            try {
                return extraerConOpenCv(frame);
            } catch (Throwable t) {
                LOG.warn("Fallback a extracción en memoria tras aviso de OpenCV: {}", t.getMessage());
            }
        }
        return extraerFallbackPuroJava(frame);
    }

    private Optional<String> extraerConOpenCv(BufferedImage frame) {
        Mat grayMat = convertirBufferedImageAGrayMat(frame);
        Mat roiMat = null;
        Mat equalizedMat = new Mat();
        Mat resizedMat = new Mat();
        try {
            Rect faceRect = detectarRostroORecuadroCentral(grayMat);
            roiMat = new Mat(grayMat, faceRect);

            // Validar contraste mínimo para descartar frames totalmente negros/planos
            if (!tieneContrasteValido(roiMat)) {
                return Optional.empty();
            }

            Imgproc.equalizeHist(roiMat, equalizedMat);
            Imgproc.resize(equalizedMat, resizedMat, new Size(GRID_SIZE, GRID_SIZE), 0, 0, Imgproc.INTER_AREA);

            double[] rawPixels = new double[VECTOR_DIMENSION];
            byte[] data = new byte[VECTOR_DIMENSION];
            resizedMat.get(0, 0, data);
            for (int i = 0; i < VECTOR_DIMENSION; i++) {
                rawPixels[i] = (data[i] & 0xFF);
            }

            return normalizarYSerializarJson(rawPixels);
        } finally {
            grayMat.release();
            if (roiMat != null) roiMat.release();
            equalizedMat.release();
            resizedMat.release();
        }
    }

    private Rect detectarRostroORecuadroCentral(Mat grayMat) {
        if (cascadeClassifier != null && !cascadeClassifier.empty()) {
            MatOfRect faces = new MatOfRect();
            try {
                cascadeClassifier.detectMultiScale(grayMat, faces, 1.1, 3, 0, new Size(40, 40), new Size());
                Rect[] rects = faces.toArray();
                if (rects.length > 0) {
                    Rect mayor = rects[0];
                    for (Rect r : rects) {
                        if (r.area() > mayor.area()) {
                            mayor = r;
                        }
                    }
                    return mayor;
                }
            } finally {
                faces.release();
            }
        }

        int w = grayMat.cols();
        int h = grayMat.rows();
        int side = Math.max(16, (int) (Math.min(w, h) * 0.56));
        int x = Math.max(0, (w - side) / 2);
        int y = Math.max(0, (h - side) / 2);
        return new Rect(x, y, Math.min(side, w - x), Math.min(side, h - y));
    }

    private boolean tieneContrasteValido(Mat roiGray) {
        int rows = roiGray.rows();
        int cols = roiGray.cols();
        int total = rows * cols;
        if (total <= 0) {
            return false;
        }
        byte[] bytes = new byte[total];
        roiGray.get(0, 0, bytes);

        double sum = 0.0;
        for (byte b : bytes) {
            sum += (b & 0xFF);
        }
        double mean = sum / total;

        double varianceSum = 0.0;
        for (byte b : bytes) {
            double diff = (b & 0xFF) - mean;
            varianceSum += diff * diff;
        }
        double stdDev = Math.sqrt(varianceSum / total);
        return stdDev >= MIN_STD_DEV_CONTRASTE;
    }

    private Mat convertirBufferedImageAGrayMat(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        Mat gray = new Mat(h, w, org.opencv.core.CvType.CV_8UC1);
        byte[] grayPixels = new byte[w * h];
        int idx = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int lum = (int) (0.299 * r + 0.587 * g + 0.114 * b);
                grayPixels[idx++] = (byte) Math.min(255, Math.max(0, lum));
            }
        }
        gray.put(0, 0, grayPixels);
        return gray;
    }

    private Optional<String> extraerFallbackPuroJava(BufferedImage frame) {
        int w = frame.getWidth();
        int h = frame.getHeight();
        int side = Math.max(16, (int) (Math.min(w, h) * 0.56));
        int startX = Math.max(0, (w - side) / 2);
        int startY = Math.max(0, (h - side) / 2);

        double[] rawPixels = new double[VECTOR_DIMENSION];
        double sum = 0.0;
        for (int gy = 0; gy < GRID_SIZE; gy++) {
            for (int gx = 0; gx < GRID_SIZE; gx++) {
                int px = startX + (gx * side) / GRID_SIZE;
                int py = startY + (gy * side) / GRID_SIZE;
                int rgb = frame.getRGB(Math.min(w - 1, px), Math.min(h - 1, py));
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                rawPixels[gy * GRID_SIZE + gx] = lum;
                sum += lum;
            }
        }
        double mean = sum / VECTOR_DIMENSION;
        double var = 0.0;
        for (double v : rawPixels) {
            var += (v - mean) * (v - mean);
        }
        if (Math.sqrt(var / VECTOR_DIMENSION) < MIN_STD_DEV_CONTRASTE) {
            return Optional.empty();
        }
        return normalizarYSerializarJson(rawPixels);
    }

    private Optional<String> normalizarYSerializarJson(double[] rawValues) {
        int n = rawValues.length;
        double sum = 0.0;
        for (double v : rawValues) {
            sum += v;
        }
        double mean = sum / n;

        double[] centered = new double[n];
        double normSq = 0.0;
        for (int i = 0; i < n; i++) {
            centered[i] = rawValues[i] - mean;
            normSq += centered[i] * centered[i];
        }
        double norm = Math.sqrt(normSq);
        if (norm < 1e-9) {
            return Optional.empty();
        }

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(", ");
            double val = centered[i] / norm;
            sb.append(String.format(Locale.US, "%.5f", val));
        }
        sb.append("]");
        return Optional.of(sb.toString());
    }

    @Override
    public BufferedImage dibujarGuiaYDeteccion(BufferedImage frame, boolean rostroDetectado, String etiqueta) {
        if (frame == null) {
            return null;
        }
        int w = frame.getWidth();
        int h = frame.getHeight();
        BufferedImage copia = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2d = copia.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.drawImage(frame, 0, 0, null);

            int side = Math.max(40, (int) (Math.min(w, h) * 0.56));
            int x = (w - side) / 2;
            int y = (h - side) / 2;

            Color colorMarco = rostroDetectado ? new Color(46, 125, 50) : new Color(165, 214, 167);
            g2d.setColor(colorMarco);
            g2d.setStroke(new BasicStroke(rostroDetectado ? 3.0f : 2.0f));
            g2d.drawRoundRect(x, y, side, side, 18, 18);

            if (etiqueta != null && !etiqueta.isBlank()) {
                g2d.setFont(new Font("SansSerif", Font.BOLD, 13));
                int textWidth = g2d.getFontMetrics().stringWidth(etiqueta);
                int boxX = Math.max(8, (w - textWidth - 20) / 2);
                int boxY = Math.max(20, y - 10);

                g2d.setColor(new Color(20, 61, 43, 215));
                g2d.fillRoundRect(boxX, boxY - 18, textWidth + 20, 24, 10, 10);
                g2d.setColor(Color.WHITE);
                g2d.drawString(etiqueta, boxX + 10, boxY - 2);
            }
        } finally {
            g2d.dispose();
        }
        return copia;
    }
}
