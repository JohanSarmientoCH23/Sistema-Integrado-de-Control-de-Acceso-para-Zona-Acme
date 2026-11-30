package com.zonaacme.sica.infrastructure.ui.components;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.transform.Rotate;
import javafx.util.Duration;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Reloj analógico + digital + fecha en vivo sincronizado a America/Bogota (UTC-05:00)
 * para coincidir con la zona horaria de Aiven Cloud MySQL.
 */
public class TopbarClockWidget extends HBox {

    private static final ZoneId ZONA_BOGOTA = ZoneId.of("America/Bogota");
    private static final Locale LOCALE_ES = new Locale("es", "CO");
    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("EEE dd MMM yyyy", LOCALE_ES);

    private final Rotate rotHora = new Rotate(0, 19, 19);
    private final Rotate rotMinuto = new Rotate(0, 19, 19);
    private final Rotate rotSegundo = new Rotate(0, 19, 19);

    private final Label digitalLabel = new Label("00:00");
    private final Label fechaLabel = new Label("");
    private final Timeline timeline;
    private boolean mostrarDosPuntos = true;

    public TopbarClockWidget() {
        setSpacing(10);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("sica-clock-box");

        Pane analogPane = construirRelojAnalogico();

        digitalLabel.getStyleClass().add("sica-clock-digital");
        fechaLabel.getStyleClass().add("sica-clock-date");
        VBox textBox = new VBox(1, digitalLabel, fechaLabel);
        textBox.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(analogPane, textBox);

        actualizarHora();
        this.timeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> actualizarHora()));
        this.timeline.setCycleCount(Animation.INDEFINITE);
        this.timeline.play();
    }

    private Pane construirRelojAnalogico() {
        Pane pane = new Pane();
        pane.setMinSize(38, 38);
        pane.setPrefSize(38, 38);
        pane.setMaxSize(38, 38);

        Circle dial = new Circle(19, 19, 18);
        dial.setFill(Color.web("#f0fdf4"));
        dial.setStroke(Color.web("#14532d"));
        dial.setStrokeWidth(2.0);

        Line manecillaHora = new Line(19, 19, 19, 10);
        manecillaHora.setStroke(Color.web("#14532d"));
        manecillaHora.setStrokeWidth(2.2);
        manecillaHora.setStrokeLineCap(StrokeLineCap.ROUND);
        manecillaHora.getTransforms().add(rotHora);

        Line manecillaMin = new Line(19, 19, 19, 6);
        manecillaMin.setStroke(Color.web("#14532d"));
        manecillaMin.setStrokeWidth(1.8);
        manecillaMin.setStrokeLineCap(StrokeLineCap.ROUND);
        manecillaMin.getTransforms().add(rotMinuto);

        Line manecillaSeg = new Line(19, 19, 19, 5);
        manecillaSeg.setStroke(Color.web("#dc2626"));
        manecillaSeg.setStrokeWidth(1.1);
        manecillaSeg.setStrokeLineCap(StrokeLineCap.ROUND);
        manecillaSeg.getTransforms().add(rotSegundo);

        Circle centro = new Circle(19, 19, 2.0, Color.web("#14532d"));

        pane.getChildren().addAll(dial, manecillaHora, manecillaMin, manecillaSeg, centro);
        return pane;
    }

    private void actualizarHora() {
        ZonedDateTime ahora = ZonedDateTime.now(ZONA_BOGOTA);
        int h = ahora.getHour();
        int m = ahora.getMinute();
        int s = ahora.getSecond();

        rotSegundo.setAngle(s * 6.0);
        rotMinuto.setAngle((m + s / 60.0) * 6.0);
        rotHora.setAngle(((h % 12) + m / 60.0) * 30.0);

        String sep = mostrarDosPuntos ? ":" : " ";
        mostrarDosPuntos = !mostrarDosPuntos;
        digitalLabel.setText(String.format("%02d%s%02d", h, sep, m));
        fechaLabel.setText(ahora.format(FMT_FECHA).replace(".", ""));
    }

    public void detener() {
        if (timeline != null) {
            timeline.stop();
        }
    }
}
