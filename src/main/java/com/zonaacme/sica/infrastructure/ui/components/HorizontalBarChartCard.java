package com.zonaacme.sica.infrastructure.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Tarjeta de barras horizontales "Aforo por empresa", replicando el diseño moderno 1:1 en JavaFX.
 */
public class HorizontalBarChartCard extends VBox {

    private static final int MAX_BARRAS = 6;

    private final Label titleLabel = new Label("Aforo por empresa");
    private final VBox rowsContainer = new VBox(8);

    public HorizontalBarChartCard() {
        setSpacing(12);
        getStyleClass().add("sica-card");

        titleLabel.getStyleClass().add("sica-card-title");
        rowsContainer.setFillWidth(true);

        getChildren().addAll(titleLabel, rowsContainer);
    }

    public void actualizarDatos(Map<String, Long> conteoPorEmpresa) {
        rowsContainer.getChildren().clear();

        if (conteoPorEmpresa == null || conteoPorEmpresa.isEmpty()) {
            titleLabel.setText("Aforo por empresa (0)");
            Label vacio = new Label("Sin personas registradas actualmente en sitio.");
            vacio.getStyleClass().add("sica-section-subtitle");
            rowsContainer.getChildren().add(vacio);
            return;
        }

        List<Map.Entry<String, Long>> ordenadas = conteoPorEmpresa.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry::getKey))
                .toList();

        int totalEmpresas = ordenadas.size();
        int mostradas = Math.min(MAX_BARRAS, totalEmpresas);
        titleLabel.setText(totalEmpresas > MAX_BARRAS
                ? "Aforo por empresa (" + mostradas + " de " + totalEmpresas + ")"
                : "Aforo por empresa (" + totalEmpresas + ")");

        long maxValor = Math.max(1L, ordenadas.get(0).getValue());

        for (int i = 0; i < mostradas; i++) {
            Map.Entry<String, Long> entry = ordenadas.get(i);
            String empresa = entry.getKey() != null ? entry.getKey() : "Sin empresa";
            long valor = entry.getValue() != null ? entry.getValue() : 0L;

            Label nameLbl = new Label(empresa);
            nameLbl.setPrefWidth(165);
            nameLbl.setMinWidth(140);
            nameLbl.setMaxWidth(165);
            nameLbl.setAlignment(Pos.CENTER_RIGHT);
            nameLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #5b6670;");

            StackPane track = new StackPane();
            track.setAlignment(Pos.CENTER_LEFT);
            track.setPrefHeight(14);
            track.setMinHeight(14);
            track.setMaxHeight(14);
            track.setStyle("-fx-background-color: #eef2ef; -fx-background-radius: 0 6px 6px 0;");
            HBox.setHgrow(track, Priority.ALWAYS);

            double ratio = Math.max(0.08, Math.min(1.0, (double) valor / (double) maxValor));
            Region fill = new Region();
            fill.setPrefHeight(14);
            fill.setMinHeight(14);
            fill.setMaxHeight(14);
            fill.setStyle("-fx-background-color: #15803d; -fx-background-radius: 0 6px 6px 0;");
            fill.maxWidthProperty().bind(track.widthProperty().multiply(ratio));
            fill.prefWidthProperty().bind(track.widthProperty().multiply(ratio));

            track.getChildren().add(fill);

            Label countLbl = new Label(String.valueOf(valor));
            countLbl.setMinWidth(26);
            countLbl.setAlignment(Pos.CENTER_RIGHT);
            countLbl.setStyle("-fx-font-size: 12px; -fx-font-weight: 700; -fx-text-fill: #1f2937;");

            HBox row = new HBox(10, nameLbl, track, countLbl);
            row.setAlignment(Pos.CENTER_LEFT);
            rowsContainer.getChildren().add(row);
        }
    }
}
