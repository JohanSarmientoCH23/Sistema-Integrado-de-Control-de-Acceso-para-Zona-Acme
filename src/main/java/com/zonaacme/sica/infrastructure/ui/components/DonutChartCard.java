package com.zonaacme.sica.infrastructure.ui.components;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Tarjeta de gráfico Donut nativo (JavaFX Arc) con total centrado y leyenda lateral
 * para "Distribución por tipo de persona".
 */
public class DonutChartCard extends VBox {

    private static final String[] PALETA = {
            "#15803d", "#2563eb", "#f59e0b", "#7c3aed", "#0d9488", "#64748b"
    };

    private final Pane arcsPane = new Pane();
    private final Label centerTotalLabel = new Label("0");
    private final VBox legendBox = new VBox(8);

    public DonutChartCard() {
        setSpacing(12);
        getStyleClass().add("sica-card");

        Label titleLabel = new Label("Distribución por tipo de persona");
        titleLabel.getStyleClass().add("sica-card-title");

        arcsPane.setMinSize(134, 134);
        arcsPane.setPrefSize(134, 134);
        arcsPane.setMaxSize(134, 134);

        Circle innerWhite = new Circle(41, Color.WHITE);

        centerTotalLabel.setStyle("-fx-font-size: 24px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        Label centerSub = new Label("en sitio");
        centerSub.setStyle("-fx-font-size: 11px; -fx-text-fill: #5b6670;");
        VBox centerText = new VBox(-2, centerTotalLabel, centerSub);
        centerText.setAlignment(Pos.CENTER);

        StackPane donutStack = new StackPane(arcsPane, innerWhite, centerText);
        donutStack.setMinSize(134, 134);
        donutStack.setMaxSize(134, 134);

        legendBox.setAlignment(Pos.CENTER_LEFT);

        HBox contentRow = new HBox(26, donutStack, legendBox);
        contentRow.setAlignment(Pos.CENTER_LEFT);
        contentRow.setPadding(new Insets(4, 0, 0, 8));

        getChildren().addAll(titleLabel, contentRow);
    }

    public void actualizarDatos(Map<String, Long> conteoPorTipo, long totalEnSitio) {
        arcsPane.getChildren().clear();
        legendBox.getChildren().clear();
        centerTotalLabel.setText(String.valueOf(totalEnSitio));

        if (conteoPorTipo == null || conteoPorTipo.isEmpty() || totalEnSitio <= 0) {
            Circle emptyRing = new Circle(67, 67, 62);
            emptyRing.setFill(Color.web("#e5e7eb"));
            arcsPane.getChildren().add(emptyRing);

            Label vacio = new Label("Sin registros activos");
            vacio.getStyleClass().add("sica-section-subtitle");
            legendBox.getChildren().add(vacio);
            return;
        }

        List<Map.Entry<String, Long>> entradas = conteoPorTipo.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue() > 0)
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .toList();

        double suma = entradas.stream().mapToLong(Map.Entry::getValue).sum();
        double startAngle = 90.0;

        for (int i = 0; i < entradas.size(); i++) {
            Map.Entry<String, Long> entry = entradas.get(i);
            String colorHex = colorParaTipo(entry.getKey(), i);
            double sweep = -(entry.getValue() / suma) * 360.0;

            Arc arc = new Arc(67, 67, 62, 62, startAngle, sweep);
            arc.setType(ArcType.ROUND);
            arc.setFill(Color.web(colorHex));
            arcsPane.getChildren().add(arc);
            startAngle += sweep;

            Region dot = new Region();
            dot.setMinSize(12, 12);
            dot.setPrefSize(12, 12);
            dot.setMaxSize(12, 12);
            dot.setStyle("-fx-background-color: " + colorHex + "; -fx-background-radius: 4px;");

            Label lbl = new Label(entry.getKey() + " (" + entry.getValue() + ")");
            lbl.setStyle("-fx-font-size: 13px; -fx-text-fill: #1f2937;");

            HBox itemRow = new HBox(8, dot, lbl);
            itemRow.setAlignment(Pos.CENTER_LEFT);
            legendBox.getChildren().add(itemRow);
        }
    }

    private String colorParaTipo(String tipo, int index) {
        if (tipo != null) {
            String lower = tipo.toLowerCase();
            if (lower.contains("trabajador")) return "#15803d";
            if (lower.contains("invitado")) return "#2563eb";
            if (lower.contains("proveedor")) return "#f59e0b";
            if (lower.contains("contratista")) return "#7c3aed";
        }
        return PALETA[index % PALETA.length];
    }
}
