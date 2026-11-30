package com.zonaacme.sica.infrastructure.hardware;

import com.zonaacme.sica.application.usecase.visita.strategy.ValidacionBiometricaStrategy;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class OpenCvBiometriaFacialAdapterTest {

    private final OpenCvBiometriaFacialAdapter adapter = new OpenCvBiometriaFacialAdapter();

    @Test
    void debeExtraerVectorFacial256DValidoYDarSimilitudMayorOIgualA099ParaLaMismaImagen() {
        BufferedImage imagenRostro = crearImagenSinteticaRostro(200, 200);

        Optional<String> optVector1 = adapter.extraerVectorFacialJson(imagenRostro);
        Optional<String> optVector2 = adapter.extraerVectorFacialJson(imagenRostro);

        assertTrue(optVector1.isPresent(), "Debe extraer un vector facial JSON válido de la imagen");
        assertTrue(optVector2.isPresent());

        double[] vec1 = ValidacionBiometricaStrategy.parsearVectorJson(optVector1.get());
        double[] vec2 = ValidacionBiometricaStrategy.parsearVectorJson(optVector2.get());

        assertEquals(OpenCvBiometriaFacialAdapter.VECTOR_DIMENSION, vec1.length, "El vector facial debe tener 256 dimensiones (16x16)");
        assertEquals(OpenCvBiometriaFacialAdapter.VECTOR_DIMENSION, vec2.length);

        double similitud = ValidacionBiometricaStrategy.calcularSimilitudCoseno(vec1, vec2);
        assertTrue(similitud >= 0.99, "La similitud coseno de la misma imagen debe ser >= 0.99, fue: " + similitud);

        BufferedImage anotada = adapter.dibujarGuiaYDeteccion(imagenRostro, true, "Rostro Verificado (100%)");
        assertNotNull(anotada);
        assertEquals(200, anotada.getWidth());
        assertEquals(200, anotada.getHeight());
    }

    private BufferedImage crearImagenSinteticaRostro(int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setPaint(new GradientPaint(0, 0, new Color(40, 50, 60), width, height, new Color(180, 190, 200)));
            g.fillRect(0, 0, width, height);

            // Óvalo facial central con contraste
            g.setColor(new Color(220, 185, 160));
            g.fillOval(50, 35, 100, 130);

            // Ojos y boca para generar gradiente y contraste
            g.setColor(new Color(30, 30, 35));
            g.fillOval(75, 75, 14, 10);
            g.fillOval(111, 75, 14, 10);
            g.fillRect(85, 125, 30, 6);
        } finally {
            g.dispose();
        }
        return img;
    }
}
