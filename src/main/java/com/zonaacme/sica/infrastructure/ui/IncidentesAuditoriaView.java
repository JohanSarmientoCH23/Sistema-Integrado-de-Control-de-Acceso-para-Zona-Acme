package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.usecase.autorizacion.AutorizacionService;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.BitacoraAuditoria;
import com.zonaacme.sica.domain.entity.Incidente;
import com.zonaacme.sica.domain.entity.Usuario;
import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.javafx.FontIcon;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * Módulo de Incidentes de Seguridad y Bitácora de Auditoría Inmutable.
 */
public class IncidentesAuditoriaView extends VBox {

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final DateTimeFormatter FORMATO_FECHA_COMPLETA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;

    private final ObservableList<Incidente> listaIncidentes = FXCollections.observableArrayList();
    private final ObservableList<BitacoraAuditoria> listaBitacora = FXCollections.observableArrayList();

    public IncidentesAuditoriaView(SicaApplicationContext context) {
        this(context, null);
    }

    public IncidentesAuditoriaView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(14);
        setPadding(new Insets(22, 28, 18, 28));
        getStyleClass().add("sica-bg");

        construirVista();
        recargarTodoAsync();
    }

    private void construirVista() {
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(2);
        boolean verBitacora = puedeVerBitacoraAuditoria();
        Label title = new Label(verBitacora ? "Incidentes de seguridad y bitácora" : "Incidentes de seguridad");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label(verBitacora
                ? "Trazabilidad completa de novedades operativas y eventos críticos"
                : "Registro y consulta de novedades operativas en portería e instalaciones");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRefrescar = new Button("Recargar registros");
        btnRefrescar.getStyleClass().add("sica-btn-secondary");
        FontIcon refreshIcon = new FontIcon("mdi2r-refresh");
        refreshIcon.setIconSize(15);
        refreshIcon.setIconColor(Color.web("#15803d"));
        btnRefrescar.setGraphic(refreshIcon);
        btnRefrescar.setOnAction(e -> {
            recargarTodoAsync();
            notificar("Registros de incidentes y bitácora recargados.", true);
        });

        header.getChildren().addAll(titleBox, spacer, btnRefrescar);

        TabPane tabPane = new TabPane();
        tabPane.getStyleClass().add("sica-tab-pane");
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        Tab tabIncidentes = new Tab("Incidentes de seguridad", construirTabIncidentes());
        tabPane.getTabs().add(tabIncidentes);

        if (verBitacora) {
            Tab tabBitacora = new Tab("Bitácora de auditoría (trazabilidad)", construirTabBitacora());
            tabPane.getTabs().add(tabBitacora);
            if (!puedeReportarIncidentes()) {
                tabPane.getSelectionModel().select(tabBitacora);
            }
        }
        getChildren().addAll(header, tabPane);
    }

    @SuppressWarnings("unchecked")
    private VBox construirTabIncidentes() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(14, 0, 0, 0));

        // Formulario nuevo incidente
        VBox formCard = new VBox(12);
        formCard.getStyleClass().add("sica-card");
        Label formTitle = new Label("Reportar nuevo incidente");
        formTitle.getStyleClass().add("sica-card-title");

        TextField visitaIdField = new TextField();
        visitaIdField.setPromptText("ej. 4");
        visitaIdField.setPrefWidth(150);

        TextField descField = new TextField();
        descField.setPromptText("Describe lo observado en portería o instalaciones...");

        Button btnReportar = new Button("Registrar incidente");
        btnReportar.getStyleClass().add("sica-btn-primary");
        btnReportar.setPrefHeight(38);
        btnReportar.setOnAction(e -> {
            Integer visitaId = null;
            if (!visitaIdField.getText().isBlank()) {
                try {
                    visitaId = Integer.parseInt(visitaIdField.getText().trim());
                } catch (NumberFormatException ex) {
                    notificar("El ID de visita debe ser un número entero o dejarse vacío.", false);
                    return;
                }
            }
            Integer finalVisitaId = visitaId;
            String descripcion = descField.getText();
            Usuario operador = context.getSesionUsuario().getUsuarioActual();

            CompletableFuture.supplyAsync(() -> context.getGestionarIncidenteUseCase().registrarIncidente(operador, finalVisitaId, descripcion))
                    .whenComplete((guardado, err) -> Platform.runLater(() -> {
                        if (err != null) {
                            Throwable causa = err.getCause() != null ? err.getCause() : err;
                            notificar("Error: " + causa.getMessage(), false);
                        } else {
                            visitaIdField.clear();
                            descField.clear();
                            notificar("Incidente #" + guardado.getId() + " registrado y auditado.", true);
                            recargarTodoAsync();
                        }
                    }));
        });

        VBox visitaBox = crearCampo("ID visita (opcional)", visitaIdField);
        visitaBox.setMaxWidth(160);
        VBox descBox = crearCampo("Descripción", descField);
        HBox.setHgrow(descBox, Priority.ALWAYS);

        HBox formRow = new HBox(12, visitaBox, descBox, btnReportar);
        formRow.setAlignment(Pos.BOTTOM_LEFT);
        formCard.getChildren().addAll(formTitle, formRow);

        // Tabla de incidentes (conserva columnas reales de Aiven 4FN)
        VBox tableCard = new VBox(10);
        tableCard.getStyleClass().add("sica-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        TableView<Incidente> tabla = new TableView<>(listaIncidentes);
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(tabla, Priority.ALWAYS);

        TableColumn<Incidente, Number> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getId()));
        colId.setMaxWidth(70);

        TableColumn<Incidente, String> colVisita = new TableColumn<>("ID visita");
        colVisita.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getVisitaId() != null ? ("Visita #" + c.getValue().getVisitaId()) : "—"
        ));
        colVisita.setMaxWidth(120);

        TableColumn<Incidente, Number> colReportadoPor = new TableColumn<>("Reportado por (ID)");
        colReportadoPor.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getReportadoPorId()));
        colReportadoPor.setMaxWidth(145);

        TableColumn<Incidente, String> colFecha = new TableColumn<>("Fecha");
        colFecha.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getFecha() != null ? c.getValue().getFecha().format(FORMATO_FECHA) : "-"
        ));
        colFecha.setMaxWidth(130);

        TableColumn<Incidente, String> colDesc = new TableColumn<>("Descripción del incidente");
        colDesc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDescripcion()));

        tabla.getColumns().addAll(colId, colVisita, colReportadoPor, colFecha, colDesc);
        tableCard.getChildren().add(tabla);

        if (puedeReportarIncidentes()) {
            root.getChildren().add(formCard);
        }
        root.getChildren().add(tableCard);
        return root;
    }

    @SuppressWarnings("unchecked")
    private VBox construirTabBitacora() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(14, 0, 0, 0));

        VBox tableCard = new VBox(10);
        tableCard.getStyleClass().add("sica-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        TableView<BitacoraAuditoria> tabla = new TableView<>(listaBitacora);
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(tabla, Priority.ALWAYS);

        TableColumn<BitacoraAuditoria, Number> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(c -> new SimpleLongProperty(c.getValue().getId()));
        colId.setMaxWidth(80);

        TableColumn<BitacoraAuditoria, String> colFecha = new TableColumn<>("Fecha y hora");
        colFecha.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getFechaHora() != null ? c.getValue().getFechaHora().format(FORMATO_FECHA_COMPLETA) : "-"
        ));
        colFecha.setMaxWidth(175);

        TableColumn<BitacoraAuditoria, String> colUsuario = new TableColumn<>("Usuario ID");
        colUsuario.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getUsuarioId() != null ? String.valueOf(c.getValue().getUsuarioId()) : "Sistema"
        ));
        colUsuario.setMaxWidth(100);

        TableColumn<BitacoraAuditoria, String> colAccion = new TableColumn<>("Acción realizada");
        colAccion.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getAccionRealizada()));
        colAccion.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                } else {
                    Label badge = new Label(item);
                    String lower = item.toLowerCase();
                    if (lower.contains("error") || lower.contains("rechaz") || lower.contains("prohib") || lower.contains("incidente")) {
                        badge.getStyleClass().add("sica-badge-danger");
                    } else if (lower.contains("ingreso") || lower.contains("aprob") || lower.contains("login")) {
                        badge.getStyleClass().add("sica-badge-success");
                    } else {
                        badge.getStyleClass().add("sica-badge-info");
                    }
                    setGraphic(badge);
                }
            }
        });

        TableColumn<BitacoraAuditoria, String> colTabla = new TableColumn<>("Tabla afectada");
        colTabla.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getTablaAfectada()));
        colTabla.setMaxWidth(140);

        TableColumn<BitacoraAuditoria, String> colReg = new TableColumn<>("Registro ID");
        colReg.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getRegistroIdAfectado() != null ? String.valueOf(c.getValue().getRegistroIdAfectado()) : "-"
        ));
        colReg.setMaxWidth(110);

        TableColumn<BitacoraAuditoria, String> colDetalles = new TableColumn<>("Detalles (JSON)");
        colDetalles.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDetallesJson()));

        tabla.getColumns().addAll(colId, colFecha, colUsuario, colAccion, colTabla, colReg, colDetalles);
        tableCard.getChildren().add(tabla);

        root.getChildren().add(tableCard);
        return root;
    }

    private VBox crearCampo(String label, javafx.scene.Node control) {
        VBox box = new VBox(4);
        Label lbl = new Label(label);
        lbl.getStyleClass().add("sica-field-label");
        box.getChildren().addAll(lbl, control);
        return box;
    }

    public void recargarTodoAsync() {
        boolean cargarBitacora = puedeVerBitacoraAuditoria();
        CompletableFuture.supplyAsync(() -> {
            List<Incidente> incidentes = context.getIncidenteRepository().listarTodos();
            List<BitacoraAuditoria> bitacora = cargarBitacora
                    ? context.getBitacoraRepository().listarUltimos(100)
                    : List.of();
            return new Object[]{incidentes, bitacora};
        }).thenAccept(res -> Platform.runLater(() -> {
            @SuppressWarnings("unchecked")
            List<Incidente> incidentes = (List<Incidente>) res[0];
            @SuppressWarnings("unchecked")
            List<BitacoraAuditoria> bitacora = (List<BitacoraAuditoria>) res[1];

            listaIncidentes.setAll(incidentes);
            listaBitacora.setAll(bitacora);
        }));
    }

    private boolean puedeVerBitacoraAuditoria() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tieneRol(u, "Auditor Externo")
                || auth.tienePermiso(u, "generar_reporte_auditoria");
    }

    private boolean puedeReportarIncidentes() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tienePermiso(u, "reportar_incidente");
    }

    private void notificar(String mensaje, boolean exito) {
        if (onToast != null) {
            onToast.accept(mensaje, exito);
        }
    }
}
