package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.usecase.token.GenerarTokenAccesoUseCase;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.TokenAcceso;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.StrokeLineCap;
import javafx.stage.FileChooser;
import javafx.util.Duration;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * Módulo de emisión de Tokens y Códigos QR de acceso temporal con vista previa ZXing,
 * anillo de cuenta regresiva en tiempo real, exportación a PNG y envío SMTP.
 */
public class TokensQrView extends VBox {

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONA_BOGOTA = ZoneId.of("America/Bogota");

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;

    private final TextField visitaIdField = new TextField("4");
    private final ComboBox<String> tipoTokenCombo = new ComboBox<>();
    private final TextField vigenciaMinutosField = new TextField("120");
    private final TextField nombreVisitanteField = new TextField("Daniela Vargas");
    private final TextField emailDestinatarioField = new TextField();
    private final TextField validarCodigoField = new TextField();

    private final ImageView qrPreviewImageView = new ImageView();
    private final Label tokenGeneradoLabel = new Label("Sin token generado");
    private final Label expiracionLabel = new Label("Genere un token para visualizar su código QR");
    private final Label estadoValidacionBadge = new Label();
    private final Label statusBannerBadge = new Label();

    // Anillo circular de cuenta regresiva
    private final Arc countdownArc = new Arc(38, 38, 32, 32, 90, 0);
    private final Label countdownLabel = new Label("--:--");
    private Timeline countdownTimeline;
    private long vigenciaTotalSegundos = 7200;
    private long segundosRestantesActuales = 0;

    private TokenAcceso ultimoTokenGenerado;
    private byte[] ultimoQrPngBytes;

    public TokensQrView(SicaApplicationContext context) {
        this(context, null);
    }

    public TokensQrView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(16);
        setPadding(new Insets(22, 28, 18, 28));
        getStyleClass().add("sica-bg");

        construirVista();
    }

    private void construirVista() {
        VBox titleBox = new VBox(2);
        Label title = new Label("Emisión de tokens temporales y códigos QR");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label("Credenciales temporales con QR descargable y envío por correo electrónico");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        statusBannerBadge.getStyleClass().add("sica-badge-success");
        statusBannerBadge.setVisible(false);
        statusBannerBadge.setManaged(false);

        HBox mainRow = new HBox(18);
        VBox.setVgrow(mainRow, Priority.ALWAYS);

        // Formulario izquierdo
        VBox formCard = new VBox(14);
        formCard.getStyleClass().add("sica-card");
        HBox.setHgrow(formCard, Priority.ALWAYS);

        Label formTitle = new Label("1. Emitir nuevo token de acceso");
        formTitle.getStyleClass().add("sica-card-title");

        tipoTokenCombo.getItems().addAll("2 - Codigo_QR", "1 - PIN_Numerico", "3 - Codigo_Barras");
        tipoTokenCombo.setValue("2 - Codigo_QR");
        tipoTokenCombo.setMaxWidth(Double.MAX_VALUE);

        HBox emitirInputsRow = new HBox(12,
                crearCampo("ID de visita", visitaIdField),
                crearCampo("Tipo de token", tipoTokenCombo),
                crearCampo("Vigencia (min)", vigenciaMinutosField)
        );

        Button btnGenerar = new Button("Generar token y código QR");
        btnGenerar.getStyleClass().add("sica-btn-primary");
        btnGenerar.setMaxWidth(Double.MAX_VALUE);
        btnGenerar.setPrefHeight(40);
        btnGenerar.setOnAction(e -> generarTokenAsync());

        // Envío por correo
        VBox emailBox = new VBox(10);
        emailBox.setStyle("-fx-border-color: #e2e8e4; -fx-border-width: 1px 0 0 0; -fx-padding: 12px 0 0 0;");
        Label emailTitle = new Label("2. Enviar por correo (SMTP)");
        emailTitle.getStyleClass().add("sica-card-title");

        String estadoSmtp = context.getNotificacionEmailPort().estaConfigurado()
                ? "SMTP configurado y activo"
                : "SMTP en modo local · configura mail.user y mail.password";
        Label smtpBadge = new Label(estadoSmtp);
        smtpBadge.getStyleClass().add(context.getNotificacionEmailPort().estaConfigurado() ? "sica-badge-success" : "sica-badge-warning");

        emailDestinatarioField.setPromptText("visitante@empresa.com");
        HBox emailInputsRow = new HBox(12,
                crearCampo("Nombre del visitante", nombreVisitanteField),
                crearCampo("Correo destinatario", emailDestinatarioField)
        );

        Button btnEnviarCorreo = new Button("Enviar credencial por correo");
        btnEnviarCorreo.getStyleClass().add("sica-btn-secondary");
        btnEnviarCorreo.setOnAction(e -> enviarTokenPorCorreoAsync());

        emailBox.getChildren().addAll(emailTitle, smtpBadge, emailInputsRow, btnEnviarCorreo);

        // Validador rápido de estado de token
        VBox validarBox = new VBox(10);
        validarBox.setStyle("-fx-border-color: #e2e8e4; -fx-border-width: 1px 0 0 0; -fx-padding: 12px 0 0 0;");
        Label valTitle = new Label("3. Consultar estado de un token");
        valTitle.getStyleClass().add("sica-card-title");

        validarCodigoField.setPromptText("Ej: 159263 o QR-472F7EF6A5");
        Button btnValidar = new Button("Validar estado");
        btnValidar.getStyleClass().add("sica-btn-secondary");
        btnValidar.setOnAction(e -> validarTokenExistenteAsync());

        estadoValidacionBadge.setVisible(false);
        estadoValidacionBadge.setManaged(false);

        HBox valRow = new HBox(10, validarCodigoField, btnValidar, estadoValidacionBadge);
        valRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(validarCodigoField, Priority.ALWAYS);
        validarBox.getChildren().addAll(valTitle, valRow);

        formCard.getChildren().addAll(formTitle, emitirInputsRow, btnGenerar, emailBox, validarBox);

        // Vista previa derecha
        VBox previewCard = new VBox(12);
        previewCard.getStyleClass().add("sica-card");
        previewCard.setPrefWidth(365);
        previewCard.setMinWidth(330);
        previewCard.setAlignment(Pos.TOP_CENTER);

        Label prevTitle = new Label("Vista previa del código QR");
        prevTitle.getStyleClass().add("sica-card-title");
        prevTitle.setMaxWidth(Double.MAX_VALUE);

        StackPane qrBox = new StackPane();
        qrBox.setPrefSize(228, 228);
        qrBox.setMaxSize(228, 228);
        qrBox.setStyle("-fx-background-color: #fafcfb; -fx-border-color: #e2e8e4; -fx-border-radius: 14px; -fx-background-radius: 14px; -fx-padding: 14px;");
        qrPreviewImageView.setFitWidth(200);
        qrPreviewImageView.setFitHeight(200);
        qrPreviewImageView.setPreserveRatio(true);
        qrBox.getChildren().add(qrPreviewImageView);

        tokenGeneradoLabel.setStyle("-fx-font-size: 19px; -fx-font-weight: 800; -fx-text-fill: #14532d;");

        StackPane countdownRing = construirAnilloCuentaRegresiva();
        expiracionLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: #5b6670;");

        Button btnGuardarPng = new Button("Guardar imagen QR (.PNG)");
        btnGuardarPng.getStyleClass().add("sica-btn-primary");
        btnGuardarPng.setOnAction(e -> guardarPngEnDisco());

        previewCard.getChildren().addAll(prevTitle, qrBox, tokenGeneradoLabel, countdownRing, expiracionLabel, btnGuardarPng);

        mainRow.getChildren().addAll(formCard, previewCard);
        getChildren().addAll(titleBox, statusBannerBadge, mainRow);
    }

    private StackPane construirAnilloCuentaRegresiva() {
        Pane ringPane = new Pane();
        ringPane.setMinSize(76, 76);
        ringPane.setPrefSize(76, 76);
        ringPane.setMaxSize(76, 76);

        Circle bgRing = new Circle(38, 38, 32);
        bgRing.setFill(null);
        bgRing.setStroke(Color.web("#e5e7eb"));
        bgRing.setStrokeWidth(6);

        countdownArc.setType(ArcType.OPEN);
        countdownArc.setFill(null);
        countdownArc.setStroke(Color.web("#15803d"));
        countdownArc.setStrokeWidth(6);
        countdownArc.setStrokeLineCap(StrokeLineCap.ROUND);

        ringPane.getChildren().addAll(bgRing, countdownArc);

        countdownLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        StackPane stack = new StackPane(ringPane, countdownLabel);
        stack.setMinSize(76, 76);
        stack.setMaxSize(76, 76);
        return stack;
    }

    private void iniciarCuentaRegresiva(LocalDateTime fechaExpiracion, int vigenciaMinutos) {
        detenerAnimaciones();
        this.vigenciaTotalSegundos = Math.max(60L, vigenciaMinutos * 60L);
        this.segundosRestantesActuales = this.vigenciaTotalSegundos;
        renderizarCuentaRegresiva();

        countdownTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            segundosRestantesActuales--;
            renderizarCuentaRegresiva();
        }));
        countdownTimeline.setCycleCount(Animation.INDEFINITE);
        countdownTimeline.play();
    }

    private void renderizarCuentaRegresiva() {
        long restantes = segundosRestantesActuales;
        if (restantes <= 0) {
            countdownLabel.setText("0:00:00");
            countdownArc.setLength(0);
            detenerAnimaciones();
            return;
        }
        long horas = restantes / 3600;
        long mins = (restantes % 3600) / 60;
        long segs = restantes % 60;
        countdownLabel.setText(String.format("%d:%02d:%02d", horas, mins, segs));

        double proporcion = Math.min(1.0, (double) restantes / (double) vigenciaTotalSegundos);
        countdownArc.setLength(-360.0 * proporcion);
    }

    public void detenerAnimaciones() {
        if (countdownTimeline != null) {
            countdownTimeline.stop();
            countdownTimeline = null;
        }
    }

    private VBox crearCampo(String label, javafx.scene.Node control) {
        VBox box = new VBox(4);
        HBox.setHgrow(box, Priority.ALWAYS);
        Label lbl = new Label(label);
        lbl.getStyleClass().add("sica-field-label");
        box.getChildren().addAll(lbl, control);
        return box;
    }

    private void generarTokenAsync() {
        int visitaId;
        int vigencia;
        try {
            visitaId = Integer.parseInt(visitaIdField.getText().trim());
            vigencia = Integer.parseInt(vigenciaMinutosField.getText().trim());
        } catch (NumberFormatException ex) {
            mostrarFeedback("El ID de visita y la vigencia en minutos deben ser numéricos.", false);
            return;
        }
        int tipoTokenId = Integer.parseInt(tipoTokenCombo.getValue().substring(0, 1));

        GenerarTokenAccesoUseCase useCase = context.getGenerarTokenAccesoUseCase();
        CompletableFuture.supplyAsync(() -> {
            TokenAcceso token = useCase.generar(visitaId, tipoTokenId, vigencia);
            BufferedImage qrImg = context.getQrServicePort().generarCodigoQr(token.getCodigoToken(), 240, 240);
            byte[] pngBytes = context.getQrServicePort().generarCodigoQrPng(token.getCodigoToken(), 300, 300);
            return new Object[]{token, qrImg, pngBytes};
        }).whenComplete((res, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                mostrarFeedback("Error generando token: " + causa.getMessage(), false);
            } else {
                ultimoTokenGenerado = (TokenAcceso) res[0];
                BufferedImage qrImg = (BufferedImage) res[1];
                ultimoQrPngBytes = (byte[]) res[2];

                qrPreviewImageView.setImage(SwingFXUtils.toFXImage(qrImg, null));
                tokenGeneradoLabel.setText(ultimoTokenGenerado.getCodigoToken());
                expiracionLabel.setText("Válido hasta " + ultimoTokenGenerado.getFechaExpiracion().format(FORMATO_FECHA));
                validarCodigoField.setText(ultimoTokenGenerado.getCodigoToken());
                iniciarCuentaRegresiva(ultimoTokenGenerado.getFechaExpiracion(), vigencia);
                mostrarFeedback("Token generado correctamente · " + ultimoTokenGenerado.getCodigoToken(), true);
            }
        }));
    }

    private void guardarPngEnDisco() {
        if (ultimoQrPngBytes == null || ultimoTokenGenerado == null) {
            mostrarFeedback("Primero genere un token para poder guardar su imagen QR.", false);
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar Código QR PNG");
        chooser.setInitialFileName("Token_" + ultimoTokenGenerado.getCodigoToken() + ".png");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Imagen PNG (*.png)", "*.png"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file != null) {
            try {
                Files.write(file.toPath(), ultimoQrPngBytes);
                mostrarFeedback("QR guardado en: " + file.getName(), true);
            } catch (Exception ex) {
                mostrarFeedback("No se pudo guardar el archivo PNG: " + ex.getMessage(), false);
            }
        }
    }

    private void enviarTokenPorCorreoAsync() {
        if (ultimoTokenGenerado == null || ultimoQrPngBytes == null) {
            mostrarFeedback("Primero genere un token de acceso antes de enviarlo por correo.", false);
            return;
        }
        String destinatario = emailDestinatarioField.getText();
        String nombreVisitante = nombreVisitanteField.getText();
        String codigo = ultimoTokenGenerado.getCodigoToken();
        String expiracion = ultimoTokenGenerado.getFechaExpiracion().format(FORMATO_FECHA);

        if (!context.getNotificacionEmailPort().estaConfigurado()) {
            mostrarFeedback("Aviso: mail.user / mail.password están vacíos en config.properties.", false);
            return;
        }

        CompletableFuture.supplyAsync(() -> context.getNotificacionEmailPort().enviarTokenAcceso(
                destinatario, nombreVisitante, codigo, expiracion, ultimoQrPngBytes
        )).thenAccept(enviado -> Platform.runLater(() -> {
            if (Boolean.TRUE.equals(enviado)) {
                mostrarFeedback("Correo con código QR enviado a: " + destinatario, true);
            } else {
                mostrarFeedback("No fue posible enviar el correo a " + destinatario, false);
            }
        }));
    }

    private void validarTokenExistenteAsync() {
        String codigo = validarCodigoField.getText();
        CompletableFuture.supplyAsync(() -> context.getValidarTokenUseCase().validarEstado(codigo))
                .thenAccept(estado -> Platform.runLater(() -> {
                    boolean esValido = "VALIDO".equalsIgnoreCase(estado);
                    estadoValidacionBadge.setText(esValido ? "Vigente" : estado);
                    estadoValidacionBadge.getStyleClass().removeAll("sica-badge-success", "sica-badge-danger");
                    estadoValidacionBadge.getStyleClass().add(esValido ? "sica-badge-success" : "sica-badge-danger");
                    estadoValidacionBadge.setVisible(true);
                    estadoValidacionBadge.setManaged(true);
                    mostrarFeedback("Estado del token '" + codigo + "': " + estado, esValido);
                }));
    }

    private void mostrarFeedback(String mensaje, boolean exito) {
        statusBannerBadge.setText(mensaje);
        statusBannerBadge.getStyleClass().removeAll("sica-badge-success", "sica-badge-danger");
        statusBannerBadge.getStyleClass().add(exito ? "sica-badge-success" : "sica-badge-danger");
        statusBannerBadge.setVisible(true);
        statusBannerBadge.setManaged(true);
        if (onToast != null) {
            onToast.accept(mensaje, exito);
        }
    }
}
