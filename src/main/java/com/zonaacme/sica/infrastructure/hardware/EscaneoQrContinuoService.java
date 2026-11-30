package com.zonaacme.sica.infrastructure.hardware;

import com.zonaacme.sica.application.port.out.BiometriaFacialPort;
import com.zonaacme.sica.application.port.out.CamaraPort;
import com.zonaacme.sica.application.port.out.QrServicePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Servicio que coordina CamaraPort, QrServicePort y BiometriaFacialPort en un hilo en segundo plano.
 * Soporta tanto detección de códigos QR como extracción de vector biométrico facial con recuadro guía,
 * aplicando cooldown para evitar lecturas repetidas y sin bloquear el hilo de UI.
 */
public class EscaneoQrContinuoService {

    private static final Logger LOG = LoggerFactory.getLogger(EscaneoQrContinuoService.class);
    public static final long DEFAULT_COOLDOWN_MS = 3000L;
    private static final long FRAME_INTERVAL_MS = 120L;
    private static final long BIO_EVAL_INTERVAL_MS = 350L;

    private final CamaraPort camaraPort;
    private final QrServicePort qrServicePort;
    private final BiometriaFacialPort biometriaFacialPort;
    private final long cooldownMs;
    private final AtomicBoolean ejecutando = new AtomicBoolean(false);

    private ScheduledExecutorService executor;
    private volatile String ultimoQrLeido = null;
    private volatile long timestampUltimaLectura = 0L;
    private volatile long timestampUltimaEvaluacionBio = 0L;
    private volatile String etiquetaGuiaActual = "Alinee QR o Rostro en el recuadro";
    private volatile boolean rostroDetectadoActual = false;

    public EscaneoQrContinuoService(CamaraPort camaraPort, QrServicePort qrServicePort) {
        this(camaraPort, qrServicePort, new OpenCvBiometriaFacialAdapter(), DEFAULT_COOLDOWN_MS);
    }

    public EscaneoQrContinuoService(CamaraPort camaraPort, QrServicePort qrServicePort, long cooldownMs) {
        this(camaraPort, qrServicePort, new OpenCvBiometriaFacialAdapter(), cooldownMs);
    }

    public EscaneoQrContinuoService(CamaraPort camaraPort,
                                    QrServicePort qrServicePort,
                                    BiometriaFacialPort biometriaFacialPort,
                                    long cooldownMs) {
        this.camaraPort = Objects.requireNonNull(camaraPort, "camaraPort no puede ser nulo");
        this.qrServicePort = Objects.requireNonNull(qrServicePort, "qrServicePort no puede ser nulo");
        this.biometriaFacialPort = Objects.requireNonNull(biometriaFacialPort, "biometriaFacialPort no puede ser nulo");
        this.cooldownMs = Math.max(500L, cooldownMs);
    }

    public synchronized boolean iniciar(int indiceCamara,
                                        Consumer<BufferedImage> onFrameCapturado,
                                        Consumer<String> onQrDetectado) {
        return iniciarEscaneoDual(indiceCamara, onFrameCapturado, onQrDetectado, null);
    }

    public synchronized boolean iniciarEscaneoDual(int indiceCamara,
                                                   Consumer<BufferedImage> onFrameCapturado,
                                                   Consumer<String> onQrDetectado,
                                                   Consumer<String> onVectorFacialDetectado) {
        if (ejecutando.get()) {
            return true;
        }
        if (!camaraPort.iniciar(indiceCamara)) {
            LOG.warn("No se pudo iniciar el escaneo continuo: cámara {} no disponible.", indiceCamara);
            return false;
        }

        reiniciarEstadoEscaneo();
        ejecutando.set(true);
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SICA-DualScanner-Daemon");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleWithFixedDelay(
                () -> procesarCicloCapturaDual(onFrameCapturado, onQrDetectado, onVectorFacialDetectado),
                0,
                FRAME_INTERVAL_MS,
                TimeUnit.MILLISECONDS
        );
        return true;
    }

    public void procesarCicloCaptura(Consumer<BufferedImage> onFrameCapturado, Consumer<String> onQrDetectado) {
        procesarCicloCapturaDual(onFrameCapturado, onQrDetectado, null);
    }

    public void procesarCicloCapturaDual(Consumer<BufferedImage> onFrameCapturado,
                                         Consumer<String> onQrDetectado,
                                         Consumer<String> onVectorFacialDetectado) {
        try {
            Optional<BufferedImage> optFrame = camaraPort.capturarFrame();
            if (optFrame.isEmpty()) {
                return;
            }
            BufferedImage rawFrame = optFrame.get();
            long ahora = System.currentTimeMillis();

            // 1. Intentar decodificar Código QR en el frame actual
            Optional<String> optQr = qrServicePort.decodificarQr(rawFrame);
            if (optQr.isPresent()) {
                String codigo = optQr.get();
                etiquetaGuiaActual = "QR Detectado: " + codigo;
                rostroDetectadoActual = true;

                if (onFrameCapturado != null) {
                    BufferedImage anotado = biometriaFacialPort.dibujarGuiaYDeteccion(rawFrame, true, etiquetaGuiaActual);
                    onFrameCapturado.accept(anotado != null ? anotado : rawFrame);
                }

                if (onQrDetectado != null && (!codigo.equals(ultimoQrLeido) || (ahora - timestampUltimaLectura) >= cooldownMs)) {
                    ultimoQrLeido = codigo;
                    timestampUltimaLectura = ahora;
                    onQrDetectado.accept(codigo);
                }
                return;
            }

            // 2. Si no hay QR, evaluar extracción biométrica cada ~350 ms
            if (onVectorFacialDetectado != null && (ahora - timestampUltimaEvaluacionBio) >= BIO_EVAL_INTERVAL_MS) {
                timestampUltimaEvaluacionBio = ahora;
                Optional<String> optVector = biometriaFacialPort.extraerVectorFacialJson(rawFrame);
                if (optVector.isPresent()) {
                    rostroDetectadoActual = true;
                    onVectorFacialDetectado.accept(optVector.get());
                } else {
                    rostroDetectadoActual = false;
                    etiquetaGuiaActual = "Alinee QR o Rostro en el recuadro";
                }
            }

            if (onFrameCapturado != null) {
                BufferedImage anotado = biometriaFacialPort.dibujarGuiaYDeteccion(rawFrame, rostroDetectadoActual, etiquetaGuiaActual);
                onFrameCapturado.accept(anotado != null ? anotado : rawFrame);
            }
        } catch (Exception e) {
            LOG.warn("Error controlado durante ciclo de escaneo dual QR/Biometría: {}", e.getMessage());
        }
    }

    public void actualizarEtiquetaGuia(String etiqueta, boolean detectado) {
        if (etiqueta != null && !etiqueta.isBlank()) {
            this.etiquetaGuiaActual = etiqueta;
        }
        this.rostroDetectadoActual = detectado;
    }

    public boolean estaEjecutando() {
        return ejecutando.get();
    }

    public synchronized void detener() {
        ejecutando.set(false);
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        camaraPort.detener();
        reiniciarEstadoEscaneo();
    }

    private void reiniciarEstadoEscaneo() {
        this.ultimoQrLeido = null;
        this.timestampUltimaLectura = 0L;
        this.timestampUltimaEvaluacionBio = 0L;
        this.etiquetaGuiaActual = "Alinee QR o Rostro en el recuadro";
        this.rostroDetectadoActual = false;
    }
}
