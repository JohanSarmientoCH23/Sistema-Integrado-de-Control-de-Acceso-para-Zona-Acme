package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.port.out.AlertaSonoraPort.TipoAlerta;
import com.zonaacme.sica.application.usecase.visita.strategy.SolicitudAcceso;
import com.zonaacme.sica.application.usecase.visita.strategy.ValidacionBiometricaStrategy;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.PerfilCompleto;
import com.zonaacme.sica.domain.entity.Persona;
import com.zonaacme.sica.domain.entity.Usuario;
import com.zonaacme.sica.domain.entity.Visita;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import org.kordamp.ikonli.javafx.FontIcon;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Módulo de Portería / Control de Acceso (Check-In y Check-Out) con Escaneo Dual en Vivo
 * (Código QR + Reconocimiento Facial Biométrico), autocompletado inteligente,
 * tarjeta de Persona Detectada, validación desde fotografía y opción de entrada automática.
 */
public class PorteriaControlAccesoView extends VBox {

    private static final long CACHE_BIO_TTL_MS = 5000L;
    private static final long AUTO_CHECKIN_COOLDOWN_MS = 4000L;
    private static final double UMBRAL_BIOMETRIA_CAMARA = ValidacionBiometricaStrategy.DEFAULT_UMBRAL_SIMILITUD;

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;

    private final ComboBox<String> metodoCombo = new ComboBox<>();
    private final TextField documentoField = new TextField();
    private final TextField tokenField = new TextField();
    private final TextField vectorBioField = new TextField();
    private final TextField placaVehiculoField = new TextField();
    private final TextField visitaSalidaIdField = new TextField();
    private final CheckBox chkEntradaAutomatica = new CheckBox("Dar entrada automática al detectar");

    private final HBox resultadoBanner = new HBox(14);
    private final Circle bannerIconCircle = new Circle(20, Color.web("#64748b"));
    private final FontIcon bannerIcon = new FontIcon("mdi2s-shield-search");
    private final Label resultadoTituloLabel = new Label("Esperando lectura o validación de acceso...");
    private final Label resultadoDetalleLabel = new Label("Inicie la cámara para escanear QR o Rostro, cargue una foto o digite los datos manualmente.");

    // Tarjeta de Persona Detectada (Autocompletado)
    private final VBox personaDetectadaCard = new VBox(5);
    private final Label detNombreLabel = new Label("Sin detección activa");
    private final Label detDocEmpresaLabel = new Label("Documento: - | Empresa: -");
    private final Label detTipoCoincidenciaLabel = new Label("Tipo: - | Método: -");
    private final Label detEstadoBadge = new Label("Esperando");

    private final ImageView camaraImageView = new ImageView();
    private final Label camaraStatusLabel = new Label("Encuadra el código QR o el rostro");
    private final Label livePillLabel = new Label("● En espera");
    private final StackPane reticleOverlay = new StackPane();
    private final Region laserLine = new Region();
    private TranslateTransition laserTransition;
    private final Button btnToggleCamara = new Button("Iniciar cámara");

    // Caché ligera en memoria para no saturar Aiven durante el stream de cámara
    private volatile List<Persona> cachePersonasBiometria = Collections.emptyList();
    private volatile List<PerfilCompleto> cachePerfilesCompletos = Collections.emptyList();
    private volatile long ultimoRefrescoCacheMs = 0L;
    private final AtomicBoolean evaluandoBioAsync = new AtomicBoolean(false);
    private volatile long ultimoAutoIngresoMs = 0L;
    private volatile Integer ultimaPersonaDetectadaId = null;

    public PorteriaControlAccesoView(SicaApplicationContext context) {
        this(context, null);
    }

    public PorteriaControlAccesoView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(14);
        setPadding(new Insets(22, 28, 18, 28));
        getStyleClass().add("sica-bg");

        construirVista();
    }

    private void construirVista() {
        // Cabecera con pill de estado de portería
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(2);
        Label title = new Label("Portería principal");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label("Validación por documento, token/QR o biometría · control anti-passback · alertas sonoras");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);

        Label operativaBadge = new Label("Portería 1 · operativa");
        operativaBadge.getStyleClass().add("sica-badge-success");
        header.getChildren().addAll(titleBox, headerSpacer, operativaBadge);

        // Banner visual de resultado con ícono circular
        resultadoBanner.getStyleClass().add("sica-banner-neutral");
        resultadoBanner.setAlignment(Pos.CENTER_LEFT);

        bannerIcon.setIconSize(20);
        bannerIcon.setIconColor(Color.WHITE);
        StackPane iconWrap = new StackPane(bannerIconCircle, bannerIcon);
        iconWrap.setMinSize(40, 40);
        iconWrap.setMaxSize(40, 40);

        resultadoTituloLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        resultadoDetalleLabel.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #5b6670;");
        VBox bannerText = new VBox(2, resultadoTituloLabel, resultadoDetalleLabel);
        resultadoBanner.getChildren().addAll(iconWrap, bannerText);

        HBox mainRow = new HBox(18);
        VBox.setVgrow(mainRow, Priority.ALWAYS);

        // Panel Izquierdo: Formulario Check-In (2 columnas) + Check-Out
        VBox formCard = new VBox(12);
        formCard.getStyleClass().add("sica-card");
        HBox.setHgrow(formCard, Priority.ALWAYS);

        HBox formHeader = new HBox(10);
        formHeader.setAlignment(Pos.CENTER_LEFT);
        Label formTitle = new Label("1. Registro de ingreso (check-in)");
        formTitle.getStyleClass().add("sica-card-title");
        Region formSpacer = new Region();
        HBox.setHgrow(formSpacer, Priority.ALWAYS);

        Button btnLimpiar = new Button("Limpiar campos");
        btnLimpiar.getStyleClass().addAll("sica-btn-secondary", "sica-btn-sm");
        btnLimpiar.setOnAction(e -> limpiarFormulario());
        formHeader.getChildren().addAll(formTitle, formSpacer, btnLimpiar);

        metodoCombo.getItems().addAll("Manual_Documento", "Escaneo_QR", "PIN_Digitado", "Biometrico_Camara", "Tarjeta_RFID");
        metodoCombo.setValue("Manual_Documento");
        metodoCombo.setMaxWidth(Double.MAX_VALUE);

        documentoField.setPromptText("Ej: 1098000111 (Activo) o 1098001666");
        tokenField.setPromptText("Ej: 159263 o QR-472F7EF6A5");
        vectorBioField.setPromptText("Autocompletado por cámara o foto");
        placaVehiculoField.setPromptText("Opcional — Ej: AAA-111");

        HBox fila1 = new HBox(12,
                crearCampo("Método de acceso", metodoCombo),
                crearCampo("Documento de identidad", documentoField)
        );
        HBox fila2 = new HBox(12,
                crearCampo("Código Token / QR / PIN", tokenField),
                crearCampo("Placa de vehículo (opcional)", placaVehiculoField)
        );

        Button btnCargarVectorDemo = new Button("Demo 4D");
        btnCargarVectorDemo.getStyleClass().addAll("sica-btn-secondary", "sica-btn-sm");
        btnCargarVectorDemo.setOnAction(e -> {
            String vecDemo = "[-0.1, 0.5, 0.9, 0.2]";
            metodoCombo.setValue("Biometrico_Camara");
            vectorBioField.setText(vecDemo);
            evaluarVectorYAutocompletarAsync(vecDemo, true);
        });

        HBox filaBio = new HBox(10, crearCampo("Vector biométrico facial (JSON)", vectorBioField), btnCargarVectorDemo);
        filaBio.setAlignment(Pos.BOTTOM_LEFT);

        HBox accionesIngresoRow = new HBox(14);
        accionesIngresoRow.setAlignment(Pos.CENTER_LEFT);

        Button btnRegistrarIngreso = new Button("Validar y registrar ingreso");
        btnRegistrarIngreso.getStyleClass().add("sica-btn-primary");
        btnRegistrarIngreso.setMaxWidth(Double.MAX_VALUE);
        btnRegistrarIngreso.setPrefHeight(40);
        HBox.setHgrow(btnRegistrarIngreso, Priority.ALWAYS);
        FontIcon checkInIcon = new FontIcon("mdi2l-location-enter");
        checkInIcon.setIconSize(17);
        checkInIcon.setIconColor(Color.WHITE);
        btnRegistrarIngreso.setGraphic(checkInIcon);
        btnRegistrarIngreso.setOnAction(e -> ejecutarIngresoAsync());

        chkEntradaAutomatica.setSelected(false);
        chkEntradaAutomatica.setStyle("-fx-font-weight: 600; -fx-font-size: 12.5px; -fx-text-fill: #14532d;");
        accionesIngresoRow.getChildren().addAll(btnRegistrarIngreso, chkEntradaAutomatica);

        // Subpanel de salida manual por ID Visita
        VBox salidaBox = new VBox(8);
        salidaBox.setStyle("-fx-border-color: #e2e8e4; -fx-border-width: 1px 0 0 0; -fx-padding: 12px 0 0 0;");
        Label salidaTitle = new Label("2. Registro de salida (check-out)");
        salidaTitle.getStyleClass().add("sica-card-title");
        visitaSalidaIdField.setPromptText("ID de visita activa (Ej: 2, 4, 6)");
        Button btnRegistrarSalida = new Button("Registrar salida");
        btnRegistrarSalida.getStyleClass().add("sica-btn-secondary");
        btnRegistrarSalida.setOnAction(e -> ejecutarSalidaPorIdAsync());
        HBox salidaInputRow = new HBox(10, visitaSalidaIdField, btnRegistrarSalida);
        salidaInputRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(visitaSalidaIdField, Priority.ALWAYS);
        salidaBox.getChildren().addAll(salidaTitle, salidaInputRow);

        formCard.getChildren().addAll(
                formHeader,
                fila1,
                fila2,
                filaBio,
                accionesIngresoRow,
                salidaBox
        );

        // Panel Derecho: Escáner Dual en Vivo (QR + Rostro) + Tarjeta Persona Detectada
        VBox camaraCard = new VBox(12);
        camaraCard.getStyleClass().add("sica-card");
        camaraCard.setPrefWidth(455);
        camaraCard.setMinWidth(410);

        Label camTitle = new Label("Escáner QR / cámara biométrica");
        camTitle.getStyleClass().add("sica-card-title");

        StackPane videoContainer = construirVisorCamara();
        VBox.setVgrow(videoContainer, Priority.ALWAYS);

        btnToggleCamara.getStyleClass().add("sica-btn-primary");
        btnToggleCamara.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(btnToggleCamara, Priority.ALWAYS);
        FontIcon camIcon = new FontIcon("mdi2c-camera");
        camIcon.setIconSize(16);
        camIcon.setIconColor(Color.WHITE);
        btnToggleCamara.setGraphic(camIcon);
        btnToggleCamara.setOnAction(e -> alternarCamaraDual());

        Button btnValidarFoto = new Button("Validar desde foto");
        btnValidarFoto.getStyleClass().add("sica-btn-secondary");
        btnValidarFoto.setMinWidth(Region.USE_PREF_SIZE);
        FontIcon photoIcon = new FontIcon("mdi2i-image-search");
        photoIcon.setIconSize(15);
        photoIcon.setIconColor(Color.web("#15803d"));
        btnValidarFoto.setGraphic(photoIcon);
        btnValidarFoto.setOnAction(e -> validarDesdeFotoDisco());

        HBox camButtonsRow = new HBox(10, btnToggleCamara, btnValidarFoto);
        camButtonsRow.setAlignment(Pos.CENTER);

        // Tarjeta de Persona Detectada
        construirTarjetaPersonaDetectada();

        camaraCard.getChildren().addAll(camTitle, videoContainer, camButtonsRow, personaDetectadaCard);

        mainRow.getChildren().addAll(formCard, camaraCard);
        getChildren().addAll(header, resultadoBanner, mainRow);
    }

    private StackPane construirVisorCamara() {
        StackPane videoContainer = new StackPane();
        videoContainer.setMinHeight(225);
        videoContainer.setPrefSize(415, 245);
        videoContainer.getStyleClass().add("sica-camera-frame");

        camaraImageView.setFitWidth(400);
        camaraImageView.setFitHeight(232);
        camaraImageView.setPreserveRatio(true);

        // Retícula punteada + línea láser (solo visible y animada cuando la cámara está encendida o en guía)
        Pane reticleBox = new Pane();
        reticleBox.setMinSize(156, 156);
        reticleBox.setPrefSize(156, 156);
        reticleBox.setMaxSize(156, 156);
        reticleBox.setStyle("-fx-border-color: #4ade80; -fx-border-width: 2.5px; -fx-border-style: segments(10, 6); -fx-border-radius: 16px;");

        laserLine.setPrefSize(150, 2);
        laserLine.setLayoutX(3);
        laserLine.setLayoutY(6);
        laserLine.setStyle("-fx-background-color: #4ade80; -fx-effect: dropshadow(gaussian, #4ade80, 10, 0.4, 0, 0);");
        laserLine.setVisible(false);
        reticleBox.getChildren().add(laserLine);

        Rectangle clip = new Rectangle(156, 156);
        clip.setArcWidth(16);
        clip.setArcHeight(16);
        reticleBox.setClip(clip);

        camaraStatusLabel.setStyle("-fx-text-fill: #86efac; -fx-font-size: 12.5px; -fx-font-weight: 600;");
        VBox guideBox = new VBox(8, reticleBox, camaraStatusLabel);
        guideBox.setAlignment(Pos.CENTER);

        reticleOverlay.getChildren().add(guideBox);
        reticleOverlay.setMouseTransparent(true);

        livePillLabel.getStyleClass().add("sica-camera-live-pill");
        StackPane.setAlignment(livePillLabel, Pos.TOP_LEFT);
        StackPane.setMargin(livePillLabel, new Insets(12, 0, 0, 12));

        videoContainer.getChildren().addAll(camaraImageView, reticleOverlay, livePillLabel);
        return videoContainer;
    }

    private void iniciarAnimacionLaser() {
        detenerAnimacionLaser();
        laserLine.setVisible(true);
        laserLine.setTranslateY(0);
        laserTransition = new TranslateTransition(Duration.seconds(1.8), laserLine);
        laserTransition.setFromY(0);
        laserTransition.setToY(142);
        laserTransition.setAutoReverse(true);
        laserTransition.setInterpolator(Interpolator.EASE_BOTH);
        laserTransition.setCycleCount(Animation.INDEFINITE);
        laserTransition.play();
    }

    private void detenerAnimacionLaser() {
        if (laserTransition != null) {
            laserTransition.stop();
            laserTransition = null;
        }
        laserLine.setVisible(false);
    }

    private void construirTarjetaPersonaDetectada() {
        personaDetectadaCard.getStyleClass().add("sica-banner-neutral");
        personaDetectadaCard.setMaxWidth(Double.MAX_VALUE);

        HBox topRow = new HBox(10);
        topRow.setAlignment(Pos.CENTER_LEFT);
        Label headerLbl = new Label("Persona detectada (pre-validación)");
        headerLbl.getStyleClass().add("sica-field-label");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        detEstadoBadge.getStyleClass().add("sica-badge-warning");
        topRow.getChildren().addAll(headerLbl, sp, detEstadoBadge);

        detNombreLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        detDocEmpresaLabel.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #1f2937;");
        detTipoCoincidenciaLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #5b6670;");

        personaDetectadaCard.getChildren().addAll(topRow, detNombreLabel, detDocEmpresaLabel, detTipoCoincidenciaLabel);
    }

    private VBox crearCampo(String labelText, javafx.scene.Node control) {
        VBox box = new VBox(4);
        HBox.setHgrow(box, Priority.ALWAYS);
        Label lbl = new Label(labelText);
        lbl.getStyleClass().add("sica-field-label");
        box.getChildren().addAll(lbl, control);
        return box;
    }

    public void limpiarFormulario() {
        documentoField.clear();
        tokenField.clear();
        vectorBioField.clear();
        placaVehiculoField.clear();
        metodoCombo.setValue("Manual_Documento");
        ultimaPersonaDetectadaId = null;

        detNombreLabel.setText("Sin detección activa");
        detDocEmpresaLabel.setText("Documento: - | Empresa: -");
        detTipoCoincidenciaLabel.setText("Tipo: - | Método: -");
        detEstadoBadge.setText("Esperando");
        detEstadoBadge.getStyleClass().removeAll("sica-badge-success", "sica-badge-danger", "sica-badge-warning");
        detEstadoBadge.getStyleClass().add("sica-badge-warning");

        resultadoBanner.getStyleClass().removeAll("sica-banner-success", "sica-banner-danger", "sica-banner-neutral");
        resultadoBanner.getStyleClass().add("sica-banner-neutral");
        bannerIconCircle.setFill(Color.web("#64748b"));
        bannerIcon.setIconLiteral("mdi2s-shield-search");
        resultadoTituloLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        resultadoDetalleLabel.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #5b6670;");
        resultadoTituloLabel.setText("Formulario limpio");
        resultadoDetalleLabel.setText("Listo para escanear o digitar el siguiente visitante.");
    }

    private void alternarCamaraDual() {
        if (context.getEscaneoQrContinuoService().estaEjecutando()) {
            detenerCamara();
            return;
        }

        camaraStatusLabel.setText("Iniciando cámara física (QR + Biometría)...");
        CompletableFuture.supplyAsync(() -> {
            refrescarCacheBiometriaSiNecesario(true);
            return context.getEscaneoQrContinuoService().iniciarEscaneoDual(
                    0,
                    frameAnotado -> {
                        Image fxImage = SwingFXUtils.toFXImage(frameAnotado, null);
                        Platform.runLater(() -> camaraImageView.setImage(fxImage));
                    },
                    this::procesarQrDetectadoEnSegundoPlano,
                    vectorJson -> evaluarVectorYAutocompletarAsync(vectorJson, false)
            );
        }).thenAccept(iniciada -> Platform.runLater(() -> {
            if (Boolean.TRUE.equals(iniciada)) {
                camaraStatusLabel.setText("");
                livePillLabel.setText("● En vivo");
                reticleOverlay.setVisible(true);
                iniciarAnimacionLaser();
                btnToggleCamara.setText("Detener cámara");
                btnToggleCamara.getStyleClass().removeAll("sica-btn-primary");
                btnToggleCamara.getStyleClass().add("sica-btn-danger");
            } else {
                camaraImageView.setImage(null);
                livePillLabel.setText("● Sin cámara");
                camaraStatusLabel.setText("No se detectó cámara física. Use 'Validar desde foto'.");
            }
        }));
    }

    private void procesarQrDetectadoEnSegundoPlano(String codigoQr) {
        CompletableFuture.supplyAsync(() -> {
            SolicitudAcceso sol = new SolicitudAcceso(null, codigoQr, null, "Escaneo_QR");
            return context.getValidadorAccesoContext().validar(sol);
        }).thenAccept(resultado -> Platform.runLater(() -> {
            metodoCombo.setValue("Escaneo_QR");
            tokenField.setText(codigoQr);

            PerfilCompleto perfil = resultado.perfilCompleto();
            if (perfil != null) {
                documentoField.setText(perfil.documentoIdentidad());
                mostrarPersonaDetectadaEnTarjeta(perfil, "Código QR (" + codigoQr + ")", resultado.autorizado(), resultado.mensaje());
                context.getEscaneoQrContinuoService().actualizarEtiquetaGuia(
                        "QR: " + perfil.nombrePersona() + " [" + perfil.estadoAcceso() + "]",
                        resultado.autorizado()
                );
            } else {
                detNombreLabel.setText("Token QR: " + codigoQr);
                detDocEmpresaLabel.setText(resultado.mensaje());
                detTipoCoincidenciaLabel.setText("Método: Escaneo_QR");
                actualizarBadgeEstadoTarjeta(resultado.autorizado(), resultado.autorizado() ? "Válido" : "Token inválido");
            }

            verificarDisparoEntradaAutomatica(resultado.personaId());
        }));
    }

    private void evaluarVectorYAutocompletarAsync(String vectorJson, boolean forzarRefresco) {
        if (!evaluandoBioAsync.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                refrescarCacheBiometriaSiNecesario(forzarRefresco);
                double[] vectorCapturado = ValidacionBiometricaStrategy.parsearVectorJson(vectorJson);

                record Match(Persona persona, double similitud) {}

                Optional<Match> mejorAbsoluto = cachePersonasBiometria.stream()
                        .filter(p -> p.getVectorBiometrico() != null && !p.getVectorBiometrico().isBlank())
                        .map(p -> {
                            try {
                                double[] base = ValidacionBiometricaStrategy.parsearVectorJson(p.getVectorBiometrico());
                                if (base.length != vectorCapturado.length) {
                                    return new Match(p, -1.0);
                                }
                                return new Match(p, ValidacionBiometricaStrategy.calcularSimilitudCoseno(vectorCapturado, base));
                            } catch (Exception e) {
                                return new Match(p, -1.0);
                            }
                        })
                        .filter(m -> m.similitud() > 0.0)
                        .max(Comparator.comparingDouble(Match::similitud));

                Optional<Match> mejor = mejorAbsoluto.filter(m -> m.similitud() >= UMBRAL_BIOMETRIA_CAMARA);

                if (mejor.isPresent()) {
                    Persona persona = mejor.get().persona();
                    double porcentaje = Math.round(mejor.get().similitud() * 1000.0) / 10.0;

                    PerfilCompleto perfil = cachePerfilesCompletos.stream()
                            .filter(pf -> pf.personaId() == persona.getId()
                                    || (persona.getDocumentoIdentidad() != null && persona.getDocumentoIdentidad().equals(pf.documentoIdentidad())))
                            .findFirst()
                            .orElse(null);

                    context.getEscaneoQrContinuoService().actualizarEtiquetaGuia(
                            persona.getNombre() + " (" + porcentaje + "%)",
                            true
                    );

                    Platform.runLater(() -> {
                        metodoCombo.setValue("Biometrico_Camara");
                        vectorBioField.setText(vectorJson);
                        if (persona.getDocumentoIdentidad() != null) {
                            documentoField.setText(persona.getDocumentoIdentidad());
                        }
                        if (perfil != null) {
                            boolean permitido = "Activo".equalsIgnoreCase(perfil.estadoAcceso());
                            mostrarPersonaDetectadaEnTarjeta(
                                    perfil,
                                    "Biometría Facial (" + porcentaje + "% coincidencia)",
                                    permitido,
                                    permitido ? "Identidad biométrica verificada" : "Persona con restricción: " + perfil.estadoAcceso()
                            );
                        }
                        verificarDisparoEntradaAutomatica(persona.getId());
                    });
                } else {
                    String detalleSim = mejorAbsoluto.isPresent()
                            ? String.format("Rostro detectado (máx: %.1f%%)", mejorAbsoluto.get().similitud() * 100.0)
                            : "Rostro detectado (Sin enrolados 256D)";
                    context.getEscaneoQrContinuoService().actualizarEtiquetaGuia(detalleSim, false);
                    if (forzarRefresco) {
                        Platform.runLater(() -> {
                            metodoCombo.setValue("Biometrico_Camara");
                            vectorBioField.setText(vectorJson);
                            actualizarBannerResultado(false,
                                    "Rostro no reconocido en Aiven",
                                    detalleSim + " · Ninguna persona enrolada supera el umbral (" + Math.round(UMBRAL_BIOMETRIA_CAMARA * 100) + "%). Enrole en 'Personas & Empresas'.");
                        });
                    }
                }
            } catch (Exception ignored) {
            } finally {
                evaluandoBioAsync.set(false);
            }
        });
    }

    private void validarDesdeFotoDisco() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar Foto para Validación Biométrica o QR (.jpg / .png)");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imágenes (*.jpg, *.jpeg, *.png)", "*.jpg", "*.jpeg", "*.png")
        );
        File file = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }

        CompletableFuture.runAsync(() -> {
            try {
                BufferedImage img = ImageIO.read(file);
                if (img == null) {
                    Platform.runLater(() -> actualizarBannerResultado(false, "Archivo inválido", "No se pudo leer la imagen seleccionada."));
                    return;
                }

                BufferedImage anotada = context.getBiometriaFacialPort().dibujarGuiaYDeteccion(img, true, "Foto: " + file.getName());
                Image fxImg = SwingFXUtils.toFXImage(anotada != null ? anotada : img, null);
                Platform.runLater(() -> {
                    camaraStatusLabel.setText("");
                    reticleOverlay.setVisible(false);
                    livePillLabel.setText("● Foto cargada");
                    camaraImageView.setImage(fxImg);
                });

                Optional<String> optQr = context.getQrServicePort().decodificarQr(img);
                if (optQr.isPresent()) {
                    procesarQrDetectadoEnSegundoPlano(optQr.get());
                    return;
                }

                Optional<String> optVector = context.getBiometriaFacialPort().extraerVectorFacialJson(img);
                if (optVector.isEmpty()) {
                    Platform.runLater(() -> actualizarBannerResultado(false, "Sin detección facial", "La imagen seleccionada no contiene un rostro con contraste suficiente."));
                    return;
                }

                evaluarVectorYAutocompletarAsync(optVector.get(), true);
            } catch (Exception ex) {
                Platform.runLater(() -> actualizarBannerResultado(false, "Error leyendo foto", ex.getMessage()));
            }
        });
    }

    private void mostrarPersonaDetectadaEnTarjeta(PerfilCompleto perfil, String metodoDetalle, boolean permitido, String subMensaje) {
        ultimaPersonaDetectadaId = perfil.personaId();
        detNombreLabel.setText(perfil.nombrePersona());
        detDocEmpresaLabel.setText("Documento: " + perfil.documentoIdentidad() + "  ·  Empresa: " + perfil.nombreEmpresa());
        detTipoCoincidenciaLabel.setText("Tipo: " + perfil.tipoPersona() + "  ·  " + metodoDetalle);
        actualizarBadgeEstadoTarjeta(permitido, perfil.estadoAcceso());

        actualizarBannerResultado(
                permitido,
                (permitido ? "Persona identificada — " : "Alerta de restricción — ") + perfil.nombrePersona(),
                subMensaje + " · Datos autocompletados en el formulario."
        );
    }

    private void actualizarBadgeEstadoTarjeta(boolean permitido, String textoBadge) {
        detEstadoBadge.setText(textoBadge);
        detEstadoBadge.getStyleClass().removeAll("sica-badge-success", "sica-badge-danger", "sica-badge-warning");
        detEstadoBadge.getStyleClass().add(permitido ? "sica-badge-success" : "sica-badge-danger");
    }

    private void verificarDisparoEntradaAutomatica(Integer personaId) {
        if (!chkEntradaAutomatica.isSelected() || personaId == null) {
            return;
        }
        long ahora = System.currentTimeMillis();
        if ((ahora - ultimoAutoIngresoMs) >= AUTO_CHECKIN_COOLDOWN_MS) {
            ultimoAutoIngresoMs = ahora;
            ejecutarIngresoAsync();
        }
    }

    private synchronized void refrescarCacheBiometriaSiNecesario(boolean forzar) {
        long ahora = System.currentTimeMillis();
        if (forzar || cachePersonasBiometria.isEmpty() || (ahora - ultimoRefrescoCacheMs) >= CACHE_BIO_TTL_MS) {
            cachePersonasBiometria = context.getPersonaRepository().listarConBiometria();
            cachePerfilesCompletos = context.getPersonaRepository().listarPerfilesCompletos();
            ultimoRefrescoCacheMs = ahora;
        }
    }

    private void ejecutarIngresoAsync() {
        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        String metodo = metodoCombo.getValue();
        String doc = documentoField.getText();
        String token = tokenField.getText();
        String bio = vectorBioField.getText();
        String placa = placaVehiculoField.getText();

        List<String> placas = new ArrayList<>();
        if (placa != null && !placa.isBlank()) {
            placas.add(placa.trim().toUpperCase());
        }

        SolicitudAcceso solicitud = new SolicitudAcceso(doc, token, bio, metodo);

        CompletableFuture.supplyAsync(() -> {
            Visita visita = context.getRegistrarIngresoUseCase().ejecutar(operador, solicitud, placas);
            context.getSincronizadorEstadoService().forzarActualizacion();
            return visita;
        }).whenComplete((visita, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                String msg = causa.getMessage() != null ? causa.getMessage() : "Acceso denegado.";
                boolean esProhibido = msg.toLowerCase().contains("prohibicion") || msg.toLowerCase().contains("prohibido")
                        || msg.toLowerCase().contains("suspendido");

                context.getAlertaSonoraPort().reproducir(esProhibido ? TipoAlerta.PERSONA_PROHIBIDA : TipoAlerta.ACCESO_DENEGADO);
                actualizarBannerResultado(false,
                        esProhibido ? "Alerta: Acceso prohibido / bloqueado" : "Acceso denegado",
                        msg);
                notificar(msg, false);
            } else if (visita != null) {
                context.getAlertaSonoraPort().reproducir(TipoAlerta.ACCESO_CONCEDIDO);
                actualizarBannerResultado(true,
                        "Acceso permitido — Visita #" + visita.getId(),
                        "Ingreso asentado exitosamente con estado 'Dentro' · Método ID: " + visita.getMetodoIngresoId());
                notificar("Ingreso autorizado (Visita #" + visita.getId() + ")", true);
                placaVehiculoField.clear();
            }
        }));
    }

    private void ejecutarSalidaPorIdAsync() {
        String rawId = visitaSalidaIdField.getText();
        if (rawId == null || rawId.isBlank()) {
            actualizarBannerResultado(false, "Datos incompletos", "Ingrese el ID de la visita activa para registrar su salida.");
            return;
        }
        int visitaId;
        try {
            visitaId = Integer.parseInt(rawId.trim());
        } catch (NumberFormatException ex) {
            actualizarBannerResultado(false, "ID inválido", "El ID de visita debe ser un número entero.");
            return;
        }

        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        String metodo = metodoCombo.getValue();

        CompletableFuture.supplyAsync(() -> {
            Visita v = context.getRegistrarSalidaUseCase().registrarSalidaNormal(operador, visitaId, metodo);
            context.getSincronizadorEstadoService().forzarActualizacion();
            return v;
        }).whenComplete((visita, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                context.getAlertaSonoraPort().reproducir(TipoAlerta.ACCESO_DENEGADO);
                actualizarBannerResultado(false, "No se pudo registrar salida", causa.getMessage());
                notificar("Error en salida: " + causa.getMessage(), false);
            } else {
                context.getAlertaSonoraPort().reproducir(TipoAlerta.ACCESO_CONCEDIDO);
                actualizarBannerResultado(true, "Salida registrada — Visita #" + visita.getId(),
                        "La visita ha pasado al estado 'Fuera' y el aforo en sitio fue actualizado.");
                notificar("Salida registrada para Visita #" + visita.getId(), true);
                visitaSalidaIdField.clear();
            }
        }));
    }

    public void detenerCamara() {
        detenerAnimacionLaser();
        context.getEscaneoQrContinuoService().detener();
        camaraImageView.setImage(null);
        reticleOverlay.setVisible(true);
        livePillLabel.setText("● En espera");
        camaraStatusLabel.setText("Encuadra el código QR o el rostro");
        btnToggleCamara.setText("Iniciar cámara");
        btnToggleCamara.getStyleClass().removeAll("sica-btn-danger");
        if (!btnToggleCamara.getStyleClass().contains("sica-btn-primary")) {
            btnToggleCamara.getStyleClass().add("sica-btn-primary");
        }
    }

    private void actualizarBannerResultado(boolean autorizado, String titulo, String detalle) {
        resultadoBanner.getStyleClass().removeAll("sica-banner-neutral", "sica-banner-success", "sica-banner-danger");
        if (autorizado) {
            resultadoBanner.getStyleClass().add("sica-banner-success");
            bannerIconCircle.setFill(Color.web("#15803d"));
            bannerIcon.setIconLiteral("mdi2c-check-bold");
            resultadoTituloLabel.setStyle("-fx-font-size: 16.5px; -fx-font-weight: 800; -fx-text-fill: #166534;");
            resultadoDetalleLabel.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #166534;");
        } else {
            resultadoBanner.getStyleClass().add("sica-banner-danger");
            bannerIconCircle.setFill(Color.web("#dc2626"));
            bannerIcon.setIconLiteral("mdi2c-close-thick");
            resultadoTituloLabel.setStyle("-fx-font-size: 16.5px; -fx-font-weight: 800; -fx-text-fill: #991b1b;");
            resultadoDetalleLabel.setStyle("-fx-font-size: 12.5px; -fx-text-fill: #991b1b;");
        }
        resultadoTituloLabel.setText(titulo);
        resultadoDetalleLabel.setText(detalle);
    }

    private void notificar(String mensaje, boolean exito) {
        if (onToast != null) {
            onToast.accept(mensaje, exito);
        }
    }
}
