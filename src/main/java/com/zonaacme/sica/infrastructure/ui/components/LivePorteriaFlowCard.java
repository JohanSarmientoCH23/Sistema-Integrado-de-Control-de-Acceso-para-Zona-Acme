package com.zonaacme.sica.infrastructure.ui.components;

import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.List;

/**
 * Tarjeta animada "Flujo en vivo de portería" en JavaFX 17 nativo.
 * Replica la escena del arco de portería con siluetas caminando en ambos sentidos
 * y pulso luminoso en la puerta, con limpieza completa al cerrar sesión.
 */
public class LivePorteriaFlowCard extends VBox {

    private static final double LANE_HEIGHT = 78.0;

    private record WalkerSpec(String colorHex, boolean haciaDerecha, double duracionSeg, double offsetSeg) {}

    private static final List<WalkerSpec> WALKERS = List.of(
            new WalkerSpec("#15803d", true, 18.0, 2.0),
            new WalkerSpec("#2563eb", true, 22.0, 9.0),
            new WalkerSpec("#f59e0b", true, 16.0, 13.0),
            new WalkerSpec("#14532d", true, 24.0, 17.0),
            new WalkerSpec("#7c3aed", true, 20.0, 5.0),
            new WalkerSpec("#2563eb", false, 19.0, 4.0),
            new WalkerSpec("#15803d", false, 23.0, 12.0),
            new WalkerSpec("#64748b", false, 17.0, 8.0)
    );

    private final Label badgeEnSitio = new Label("→ En sitio · 0");
    private final Label badgePendientes = new Label("← Pendientes · 0");
    private final Pane lanePane = new Pane();
    private final Region gateNode = new Region();
    private final Region floorLine = new Region();

    private final List<Animation> animacionesActivas = new ArrayList<>();
    private final List<Group> walkerNodes = new ArrayList<>();
    private Timeline gatePulseTimeline;

    public LivePorteriaFlowCard() {
        setSpacing(8);
        getStyleClass().add("sica-card");
        setPadding(new Insets(14, 20, 14, 20));

        // Cabecera
        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label("Flujo en vivo de portería");
        title.getStyleClass().add("sica-card-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        badgeEnSitio.getStyleClass().add("sica-badge-success");
        badgePendientes.getStyleClass().add("sica-badge-info");

        header.getChildren().addAll(title, spacer, badgeEnSitio, badgePendientes);

        // Carril animado
        lanePane.setMinHeight(LANE_HEIGHT);
        lanePane.setPrefHeight(LANE_HEIGHT);
        lanePane.setMaxHeight(LANE_HEIGHT);
        lanePane.setStyle("-fx-background-color: linear-gradient(to bottom, #f0fdf4, #dcfce7); -fx-background-radius: 10px;");

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(lanePane.widthProperty());
        clip.heightProperty().set(LANE_HEIGHT);
        clip.setArcWidth(20);
        clip.setArcHeight(20);
        lanePane.setClip(clip);

        // Línea de piso
        floorLine.setPrefHeight(2);
        floorLine.setLayoutY(LANE_HEIGHT - 10);
        floorLine.setStyle("-fx-background-color: #86efac;");
        floorLine.prefWidthProperty().bind(lanePane.widthProperty());

        // Arco/puerta de portería al 58% del ancho
        gateNode.setPrefSize(56, 60);
        gateNode.setLayoutY(LANE_HEIGHT - 68);
        gateNode.setStyle(
                "-fx-border-color: #15803d #15803d transparent #15803d;" +
                "-fx-border-width: 3.5px 3.5px 0 3.5px;" +
                "-fx-border-radius: 16px 16px 0 0;" +
                "-fx-background-color: rgba(255,255,255,0.35);" +
                "-fx-background-radius: 16px 16px 0 0;"
        );
        gateNode.layoutXProperty().bind(lanePane.widthProperty().multiply(0.58));

        DropShadow gateGlow = new DropShadow();
        gateGlow.setColor(Color.rgb(34, 197, 94, 0.45));
        gateGlow.setRadius(4);
        gateNode.setEffect(gateGlow);

        gatePulseTimeline = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(gateGlow.radiusProperty(), 4),
                        new KeyValue(gateGlow.colorProperty(), Color.rgb(34, 197, 94, 0.55))),
                new KeyFrame(Duration.seconds(1.4),
                        new KeyValue(gateGlow.radiusProperty(), 20),
                        new KeyValue(gateGlow.colorProperty(), Color.rgb(34, 197, 94, 0.05)))
        );
        gatePulseTimeline.setCycleCount(Animation.INDEFINITE);
        gatePulseTimeline.play();

        lanePane.getChildren().addAll(floorLine, gateNode);

        // Crear siluetas
        for (WalkerSpec spec : WALKERS) {
            Group silueta = crearSilueta(spec.colorHex());
            silueta.setLayoutY(LANE_HEIGHT - 50);
            walkerNodes.add(silueta);
            lanePane.getChildren().add(silueta);
        }

        lanePane.widthProperty().addListener((obs, oldW, newW) -> {
            if (newW != null && newW.doubleValue() > 80) {
                reiniciarWalkers(newW.doubleValue());
            }
        });

        getChildren().addAll(header, lanePane);
    }

    private Group crearSilueta(String colorHex) {
        Color fill = Color.web(colorHex);

        Circle cabeza = new Circle(12, 7, 5.8, fill);

        Rectangle torso = new Rectangle(5, 14.5, 14, 16.5);
        torso.setArcWidth(10);
        torso.setArcHeight(10);
        torso.setFill(fill);

        Rectangle piernaIzq = new Rectangle(6, 29, 4, 9.5);
        piernaIzq.setArcWidth(4);
        piernaIzq.setArcHeight(4);
        piernaIzq.setFill(fill);

        Rectangle piernaDer = new Rectangle(14, 29, 4, 9.5);
        piernaDer.setArcWidth(4);
        piernaDer.setArcHeight(4);
        piernaDer.setFill(fill);

        return new Group(cabeza, torso, piernaIzq, piernaDer);
    }

    private void reiniciarWalkers(double anchoCarril) {
        detenerWalkers();

        for (int i = 0; i < WALKERS.size(); i++) {
            WalkerSpec spec = WALKERS.get(i);
            Group nodo = walkerNodes.get(i);

            TranslateTransition walkX = new TranslateTransition(Duration.seconds(spec.duracionSeg()), nodo);
            if (spec.haciaDerecha()) {
                walkX.setFromX(-36);
                walkX.setToX(anchoCarril + 36);
            } else {
                walkX.setFromX(anchoCarril + 36);
                walkX.setToX(-36);
            }
            walkX.setInterpolator(Interpolator.LINEAR);
            walkX.setCycleCount(Animation.INDEFINITE);
            walkX.jumpTo(Duration.seconds(spec.offsetSeg() % spec.duracionSeg()));
            walkX.play();

            TranslateTransition bobY = new TranslateTransition(Duration.seconds(0.55), nodo);
            bobY.setFromY(0);
            bobY.setToY(-3);
            bobY.setAutoReverse(true);
            bobY.setInterpolator(Interpolator.EASE_BOTH);
            bobY.setCycleCount(Animation.INDEFINITE);
            bobY.jumpTo(Duration.seconds((i * 0.13) % 0.55));
            bobY.play();

            animacionesActivas.add(walkX);
            animacionesActivas.add(bobY);
        }
    }

    public void actualizarContadores(long enSitio, long pendientes) {
        badgeEnSitio.setText("→ En sitio · " + enSitio);
        badgePendientes.setText("← Pendientes · " + pendientes);
    }

    private void detenerWalkers() {
        for (Animation anim : animacionesActivas) {
            anim.stop();
        }
        animacionesActivas.clear();
    }

    public void detener() {
        detenerWalkers();
        if (gatePulseTimeline != null) {
            gatePulseTimeline.stop();
        }
    }
}
