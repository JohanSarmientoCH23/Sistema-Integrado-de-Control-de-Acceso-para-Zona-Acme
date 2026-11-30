package com.zonaacme.sica.application.port.out;

import java.awt.image.BufferedImage;
import java.util.Optional;

/**
 * Puerto de salida para extracción de vectores biométricos faciales y renderizado de guía visual.
 */
public interface BiometriaFacialPort {
    Optional<String> extraerVectorFacialJson(BufferedImage frame);
    BufferedImage dibujarGuiaYDeteccion(BufferedImage frame, boolean rostroDetectado, String etiqueta);
}
