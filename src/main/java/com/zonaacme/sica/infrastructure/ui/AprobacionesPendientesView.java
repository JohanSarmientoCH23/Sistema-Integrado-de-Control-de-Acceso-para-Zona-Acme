package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.port.out.AlertaSonoraPort.TipoAlerta;
import com.zonaacme.sica.application.sync.AforoObserver;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.AforoActual;
import com.zonaacme.sica.domain.entity.Usuario;
import com.zonaacme.sica.domain.entity.VisitaPendiente;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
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
 * Módulo de Aprobaciones Pendientes en tiempo real (implementa AforoObserver).
 * Permite aprobar o rechazar solicitudes de ingreso de visitantes (vw_visitas_pendientes).
 */
public class AprobacionesPendientesView extends VBox implements AforoObserver {

    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;
    private final ObservableList<VisitaPendiente> listaPendientes = FXCollections.observableArrayList();

    private final Label pendientesCountBadge = new Label("0 pendientes");
    private final VBox skeletonBox = new VBox(10);

    public AprobacionesPendientesView(SicaApplicationContext context) {
        this(context, null);
    }

    public AprobacionesPendientesView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(18);
        setPadding(new Insets(24, 28, 20, 28));
        getStyleClass().add("sica-bg");

        construirVista();
        context.getSincronizadorEstadoService().suscribir(this);
        recargarAsync();
    }

    @SuppressWarnings("unchecked")
    private void construirVista() {
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(2);
        Label title = new Label("Visitas pendientes de aprobación");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label("Bandeja sincronizada en tiempo real para funcionarios y supervisores");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        pendientesCountBadge.getStyleClass().add("sica-badge-warning");

        Button btnRefrescar = new Button("Refrescar bandeja");
        btnRefrescar.getStyleClass().add("sica-btn-secondary");
        FontIcon refreshIcon = new FontIcon("mdi2r-refresh");
        refreshIcon.setIconSize(15);
        refreshIcon.setIconColor(Color.web("#15803d"));
        btnRefrescar.setGraphic(refreshIcon);
        btnRefrescar.setOnAction(e -> recargarAsync());

        header.getChildren().addAll(titleBox, spacer, pendientesCountBadge, btnRefrescar);

        VBox card = new VBox(14);
        card.getStyleClass().add("sica-card");
        VBox.setVgrow(card, Priority.ALWAYS);

        TableView<VisitaPendiente> tabla = new TableView<>(listaPendientes);
        tabla.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tabla.setPlaceholder(new Label("No hay solicitudes pendientes de aprobación en este momento."));
        VBox.setVgrow(tabla, Priority.ALWAYS);

        TableColumn<VisitaPendiente, String> colDoc = new TableColumn<>("Documento");
        colDoc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().documentoIdentidad()));

        TableColumn<VisitaPendiente, String> colVisitante = new TableColumn<>("Visitante");
        colVisitante.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().visitante()));

        TableColumn<VisitaPendiente, String> colEmpresa = new TableColumn<>("Empresa destino");
        colEmpresa.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().empresaDestino()));

        TableColumn<VisitaPendiente, String> colHora = new TableColumn<>("Hora de solicitud");
        colHora.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().horaSolicitud() != null ? c.getValue().horaSolicitud().format(FORMATO_HORA) : "-"
        ));
        colHora.setMaxWidth(150);

        TableColumn<VisitaPendiente, Void> colAcciones = new TableColumn<>("Decisión");
        colAcciones.setCellFactory(param -> new TableCell<>() {
            private final Button btnAprobar = new Button("Aprobar");
            private final Button btnRechazar = new Button("Rechazar");
            private final HBox box = new HBox(8, btnAprobar, btnRechazar);

            {
                box.setAlignment(Pos.CENTER_LEFT);
                btnAprobar.getStyleClass().addAll("sica-btn-primary", "sica-btn-sm");
                btnRechazar.getStyleClass().addAll("sica-btn-danger-outline", "sica-btn-sm");

                btnAprobar.setOnAction(e -> {
                    VisitaPendiente vp = getTableView().getItems().get(getIndex());
                    procesarAprobacionAsync(vp, true);
                });
                btnRechazar.setOnAction(e -> {
                    VisitaPendiente vp = getTableView().getItems().get(getIndex());
                    procesarAprobacionAsync(vp, false);
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : box);
            }
        });

        tabla.getColumns().addAll(colDoc, colVisitante, colEmpresa, colHora, colAcciones);

        // Indicador skeleton visible únicamente durante la recarga asíncrona
        construirSkeletonCarga();

        card.getChildren().addAll(tabla, skeletonBox);
        getChildren().addAll(header, card);
    }

    private void construirSkeletonCarga() {
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setMaxSize(18, 18);
        Label lbl = new Label("Buscando nuevas solicitudes...");
        lbl.setStyle("-fx-text-fill: #5b6670; -fx-font-weight: 600; -fx-font-size: 13px;");
        HBox topRow = new HBox(10, spinner, lbl);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Region bar1 = crearBarraSkeleton(1.0);
        Region bar2 = crearBarraSkeleton(0.8);
        Region bar3 = crearBarraSkeleton(0.6);

        skeletonBox.getChildren().addAll(topRow, bar1, bar2, bar3);
        skeletonBox.setPadding(new Insets(12, 0, 4, 0));
        setCargando(false);
    }

    private Region crearBarraSkeleton(double factorAncho) {
        Region bar = new Region();
        bar.setPrefHeight(28);
        bar.setMinHeight(28);
        bar.setMaxHeight(28);
        bar.setStyle("-fx-background-color: linear-gradient(to right, #eef2ef, #f8faf9, #eef2ef); -fx-background-radius: 10px;");
        bar.maxWidthProperty().bind(skeletonBox.widthProperty().multiply(factorAncho));
        return bar;
    }

    private void setCargando(boolean cargando) {
        skeletonBox.setVisible(cargando);
        skeletonBox.setManaged(cargando);
    }

    @Override
    public void onEstadoActualizado(List<AforoActual> aforoActual, List<VisitaPendiente> visitasPendientes) {
        Platform.runLater(() -> {
            listaPendientes.setAll(visitasPendientes);
            int total = visitasPendientes != null ? visitasPendientes.size() : 0;
            pendientesCountBadge.setText(total + (total == 1 ? " pendiente" : " pendientes"));
            setCargando(false);
        });
    }

    private void recargarAsync() {
        setCargando(true);
        CompletableFuture.runAsync(() -> context.getSincronizadorEstadoService().forzarActualizacion())
                .whenComplete((v, err) -> Platform.runLater(() -> setCargando(false)));
    }

    private void procesarAprobacionAsync(VisitaPendiente vp, boolean aprobar) {
        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        CompletableFuture.runAsync(() -> {
            if (aprobar) {
                context.getGestionarAprobacionVisitaUseCase().aprobarVisita(operador, vp.visitaId());
            } else {
                context.getGestionarAprobacionVisitaUseCase().rechazarVisita(operador, vp.visitaId(), "Rechazada desde bandeja UI");
            }
            context.getSincronizadorEstadoService().forzarActualizacion();
        }).whenComplete((v, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                notificar("Error: " + causa.getMessage(), false);
            } else {
                context.getAlertaSonoraPort().reproducir(aprobar ? TipoAlerta.ACCESO_CONCEDIDO : TipoAlerta.ACCESO_DENEGADO);
                notificar((aprobar ? "Visita aprobada para " : "Visita rechazada para ") + vp.visitante(), aprobar);
            }
        }));
    }

    private void notificar(String mensaje, boolean exito) {
        if (onToast != null) {
            onToast.accept(mensaje, exito);
        }
    }
}
