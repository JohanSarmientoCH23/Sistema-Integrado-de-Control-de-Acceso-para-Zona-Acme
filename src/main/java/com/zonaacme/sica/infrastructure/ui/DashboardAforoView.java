package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.port.out.AlertaSonoraPort.TipoAlerta;
import com.zonaacme.sica.application.sync.AforoObserver;
import com.zonaacme.sica.application.usecase.autorizacion.AutorizacionService;
import com.zonaacme.sica.application.usecase.reporte.ResumenAforo;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.AforoActual;
import com.zonaacme.sica.domain.entity.Usuario;
import com.zonaacme.sica.domain.entity.VisitaPendiente;
import com.zonaacme.sica.infrastructure.ui.components.DonutChartCard;
import com.zonaacme.sica.infrastructure.ui.components.HorizontalBarChartCard;
import com.zonaacme.sica.infrastructure.ui.components.LivePorteriaFlowCard;
import com.zonaacme.sica.infrastructure.ui.components.UiBadgeFactory;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Polyline;
import javafx.stage.FileChooser;
import org.kordamp.ikonli.javafx.FontIcon;

import java.io.File;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * Módulo de Dashboard y Aforo en Vivo (implementa AforoObserver).
 * Rediseño corporativo con KPIs de acento lateral + sparklines, barras horizontales por empresa,
 * donut nativo por tipo de persona, tabla estilizada y exportación de PDF de evacuación.
 */
public class DashboardAforoView extends VBox implements AforoObserver {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;

    private final ObservableList<AforoActual> listaAforo = FXCollections.observableArrayList();
    private final FilteredList<AforoActual> listaFiltrada = new FilteredList<>(listaAforo, p -> true);

    private final Label kpiEnSitioValue = new Label("0");
    private final Label kpiPendientesValue = new Label("0");
    private final Label kpiEmpresasValue = new Label("0");

    private final LivePorteriaFlowCard porteriaFlowCard = new LivePorteriaFlowCard();
    private final HorizontalBarChartCard barChartCard = new HorizontalBarChartCard();
    private final DonutChartCard donutChartCard = new DonutChartCard();
    private final TextField filtroField = new TextField();

    public DashboardAforoView(SicaApplicationContext context) {
        this(context, null);
    }

    public DashboardAforoView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(0);
        setPadding(Insets.EMPTY);
        getStyleClass().add("sica-bg");

        construirVista();
        context.getSincronizadorEstadoService().suscribir(this);
        recargarDatosAsync();
    }

    @SuppressWarnings("unchecked")
    private void construirVista() {
        // Cabecera
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(2);
        Label title = new Label("Dashboard de aforo en tiempo real");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label("Monitoreo sincronizado multi-PC de personas dentro del complejo");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRefrescar = new Button("Sincronizar ahora");
        btnRefrescar.getStyleClass().add("sica-btn-secondary");
        FontIcon refreshIcon = new FontIcon("mdi2r-refresh");
        refreshIcon.setIconSize(15);
        refreshIcon.setIconColor(Color.web("#15803d"));
        btnRefrescar.setGraphic(refreshIcon);
        btnRefrescar.setOnAction(e -> {
            recargarDatosAsync();
            notificar("Sincronizando aforo desde Aiven MySQL...", true);
        });

        Button btnEvacuacion = new Button("Reporte evacuación PDF");
        btnEvacuacion.getStyleClass().add("sica-btn-danger");
        FontIcon pdfIcon = new FontIcon("mdi2f-file-pdf-box");
        pdfIcon.setIconSize(17);
        pdfIcon.setIconColor(Color.WHITE);
        btnEvacuacion.setGraphic(pdfIcon);
        btnEvacuacion.setOnAction(e -> confirmarYGenerarPdfEvacuacion());

        header.getChildren().addAll(titleBox, spacer, btnRefrescar);
        if (puedeExportarEvacuacionPdf()) {
            header.getChildren().add(btnEvacuacion);
        }

        // Tarjetas KPI con borde lateral de color y sparklines
        HBox kpiRow = new HBox(18);
        HBox kpi1 = crearTarjetaKpi("Personas en sitio", kpiEnSitioValue, null, null, "#15803d");
        HBox kpi2 = crearTarjetaKpi("Visitas pendientes de aprobación", kpiPendientesValue, "sica-kpi-card-amber", "sica-kpi-value-amber", "#d97706");
        HBox kpi3 = crearTarjetaKpi("Empresas con personal en sitio", kpiEmpresasValue, "sica-kpi-card-blue", "sica-kpi-value-blue", "#2563eb");
        HBox.setHgrow(kpi1, Priority.ALWAYS);
        HBox.setHgrow(kpi2, Priority.ALWAYS);
        HBox.setHgrow(kpi3, Priority.ALWAYS);
        kpiRow.getChildren().addAll(kpi1, kpi2, kpi3);

        // Fila de gráficos modernos (Barras horizontales + Donut nativo)
        HBox chartsRow = new HBox(18);
        barChartCard.setMinHeight(210);
        donutChartCard.setMinHeight(210);
        HBox.setHgrow(barChartCard, Priority.ALWAYS);
        HBox.setHgrow(donutChartCard, Priority.ALWAYS);
        barChartCard.setPrefWidth(560);
        donutChartCard.setPrefWidth(400);
        chartsRow.getChildren().addAll(barChartCard, donutChartCard);

        // Tabla de Aforo en Vivo
        VBox tableCard = new VBox(12);
        tableCard.getStyleClass().add("sica-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        HBox filterBar = new HBox(12);
        filterBar.setAlignment(Pos.CENTER_LEFT);
        Label tableTitle = new Label("Personas actualmente en sitio");
        tableTitle.getStyleClass().add("sica-card-title");
        Region filterSpacer = new Region();
        HBox.setHgrow(filterSpacer, Priority.ALWAYS);

        filtroField.setPromptText("Buscar por nombre, documento o empresa...");
        filtroField.setPrefWidth(310);
        filtroField.textProperty().addListener((obs, oldVal, newVal) -> {
            String term = newVal != null ? newVal.trim().toLowerCase() : "";
            listaFiltrada.setPredicate(item -> {
                if (term.isEmpty()) return true;
                return (item.nombrePersona() != null && item.nombrePersona().toLowerCase().contains(term))
                        || (item.documentoIdentidad() != null && item.documentoIdentidad().toLowerCase().contains(term))
                        || (item.empresa() != null && item.empresa().toLowerCase().contains(term));
            });
        });

        filterBar.getChildren().addAll(tableTitle, filterSpacer, filtroField);

        TableView<AforoActual> tabla = new TableView<>(listaFiltrada);
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tabla.setPlaceholder(new Label("No hay personas registradas actualmente en sitio."));
        VBox.setVgrow(tabla, Priority.ALWAYS);

        TableColumn<AforoActual, String> colDoc = new TableColumn<>("Documento");
        colDoc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().documentoIdentidad()));

        TableColumn<AforoActual, String> colNombre = new TableColumn<>("Nombre completo");
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().nombrePersona()));

        TableColumn<AforoActual, String> colEmpresa = new TableColumn<>("Empresa");
        colEmpresa.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().empresa()));

        TableColumn<AforoActual, String> colTipo = new TableColumn<>("Tipo");
        colTipo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().tipoPersona()));
        colTipo.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : UiBadgeFactory.crearBadgeTipoPersona(item));
            }
        });

        TableColumn<AforoActual, String> colEntrada = new TableColumn<>("Entrada");
        colEntrada.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().fechaEntrada() != null ? c.getValue().fechaEntrada().format(FORMATO_HORA) : "-"
        ));
        colEntrada.setMaxWidth(95);

        TableColumn<AforoActual, String> colMetodo = new TableColumn<>("Método");
        colMetodo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().metodoIngreso()));

        TableColumn<AforoActual, Void> colAccion = new TableColumn<>("Acción");
        colAccion.setCellFactory(param -> new TableCell<>() {
            private final Button btnSalida = new Button("Registrar salida");
            {
                btnSalida.getStyleClass().addAll("sica-btn-danger-outline", "sica-btn-sm");
                btnSalida.setOnAction(e -> {
                    AforoActual item = getTableView().getItems().get(getIndex());
                    registrarSalidaRapidaAsync(item);
                });
            }
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : btnSalida);
            }
        });

        tabla.getColumns().addAll(colDoc, colNombre, colEmpresa, colTipo, colEntrada, colMetodo);
        if (puedeRegistrarSalidas()) {
            tabla.getColumns().add(colAccion);
        }
        tabla.setMinHeight(210);
        tabla.setPrefHeight(240);
        tableCard.getChildren().addAll(filterBar, tabla);

        VBox content = new VBox(16, header, kpiRow, porteriaFlowCard, chartsRow, tableCard);
        content.setPadding(new Insets(22, 28, 20, 28));
        content.setFillWidth(true);

        ScrollPane scrollPane = new ScrollPane(content);
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.getStyleClass().add("sica-scroll");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        getChildren().add(scrollPane);
    }

    private HBox crearTarjetaKpi(String titulo, Label valorLabel, String cardExtraClass, String valExtraClass, String sparkColor) {
        HBox card = new HBox(12);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("sica-kpi-card");
        if (cardExtraClass != null) {
            card.getStyleClass().add(cardExtraClass);
        }

        Label lbl = new Label(titulo);
        lbl.getStyleClass().add("sica-kpi-label");
        valorLabel.getStyleClass().add("sica-kpi-value");
        if (valExtraClass != null) {
            valorLabel.getStyleClass().add(valExtraClass);
        }

        VBox textCol = new VBox(2, lbl, valorLabel);
        HBox.setHgrow(textCol, Priority.ALWAYS);

        Polyline sparkline = UiBadgeFactory.crearSparkline(sparkColor);
        card.getChildren().addAll(textCol, sparkline);
        return card;
    }

    @Override
    public void onEstadoActualizado(List<AforoActual> aforoActual, List<VisitaPendiente> visitasPendientes) {
        CompletableFuture.supplyAsync(() -> context.getGenerarEstadisticasAforoUseCase().generarResumen())
                .thenAccept(resumen -> Platform.runLater(() -> actualizarInterfazConDatos(aforoActual, resumen)));
    }

    public void recargarDatosAsync() {
        CompletableFuture.runAsync(() -> context.getSincronizadorEstadoService().forzarActualizacion());
    }

    private void actualizarInterfazConDatos(List<AforoActual> aforoActual, ResumenAforo resumen) {
        listaAforo.setAll(aforoActual);
        if (resumen != null) {
            kpiEnSitioValue.setText(String.valueOf(resumen.totalEnSitio()));
            kpiPendientesValue.setText(String.valueOf(resumen.totalPendientes()));
            kpiEmpresasValue.setText(String.valueOf(resumen.conteoPorEmpresa().size()));

            porteriaFlowCard.actualizarContadores(resumen.totalEnSitio(), resumen.totalPendientes());
            barChartCard.actualizarDatos(resumen.conteoPorEmpresa());
            donutChartCard.actualizarDatos(resumen.conteoPorTipoPersona(), resumen.totalEnSitio());
        }
    }

    public void detenerAnimaciones() {
        porteriaFlowCard.detener();
    }

    private void registrarSalidaRapidaAsync(AforoActual item) {
        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        CompletableFuture.runAsync(() -> {
            context.getRegistrarSalidaUseCase().registrarSalidaNormal(operador, item.visitaId(), item.metodoIngreso());
            context.getSincronizadorEstadoService().forzarActualizacion();
        }).whenComplete((v, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                notificar("Error: " + causa.getMessage(), false);
            } else {
                notificar("Salida registrada para " + item.nombrePersona(), true);
            }
        }));
    }

    private void confirmarYGenerarPdfEvacuacion() {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Protocolo de Evacuación — SICA Zona Acme");
        confirm.setHeaderText("¿Desea emitir el Reporte Oficial de Evacuación en PDF y activar la alerta sonora?");
        confirm.setContentText("Se generará la lista oficial de todas las personas actualmente en sitio con casilla de verificación para el punto de encuentro.");

        Optional<ButtonType> result = confirm.showAndWait();
        if (result.isEmpty() || result.get() != ButtonType.OK) {
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar Reporte Oficial de Evacuación PDF");
        chooser.setInitialFileName("Reporte_Evacuacion_SICA_ZonaAcme.pdf");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF (*.pdf)", "*.pdf"));

        File destinoFile = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (destinoFile == null) {
            return;
        }

        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        Path destinoPath = destinoFile.toPath();

        context.getAlertaSonoraPort().reproducir(TipoAlerta.EMERGENCIA_EVACUACION);

        CompletableFuture.supplyAsync(() -> context.getExportarReporteEvacuacionUseCase().ejecutar(operador, destinoPath))
                .whenComplete((pathGenerado, err) -> Platform.runLater(() -> {
                    if (err != null) {
                        Throwable causa = err.getCause() != null ? err.getCause() : err;
                        notificar("Error generando PDF: " + causa.getMessage(), false);
                    } else {
                        notificar("PDF de evacuación generado: " + pathGenerado.getFileName(), true);
                        Alert okAlert = new Alert(Alert.AlertType.INFORMATION);
                        okAlert.setTitle("Reporte de Evacuación Generado");
                        okAlert.setHeaderText("Documento PDF exportado exitosamente");
                        okAlert.setContentText("Ruta: " + pathGenerado.toAbsolutePath());
                        okAlert.showAndWait();
                    }
                }));
    }

    private boolean puedeExportarEvacuacionPdf() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tienePermiso(u, "generar_reporte_visitas");
    }

    private boolean puedeRegistrarSalidas() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tieneRol(u, "Supervisor de Seguridad")
                || auth.tieneRol(u, "Guarda de Entrada Principal")
                || auth.tieneRol(u, "Guarda de Parqueadero")
                || auth.tienePermiso(u, "registrar_visita_manual")
                || auth.tienePermiso(u, "cerrar_visita_forzada");
    }

    private void notificar(String texto, boolean exito) {
        if (onToast != null) {
            onToast.accept(texto, exito);
        }
    }
}
