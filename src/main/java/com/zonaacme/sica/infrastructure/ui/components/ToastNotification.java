package com.zonaacme.sica.infrastructure.ui.components;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.util.Duration;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Notificación flotante tipo Toast posicionada en la esquina inferior derecha del shell principal.
 */
public class ToastNotification extends HBox {

    private final FontIcon icon = new FontIcon("mdi2c-check-circle");
    private final Label messageLabel = new Label();
    private SequentialTransition activeAnimation;

    public ToastNotification() {
        setSpacing(10);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("sica-toast");
        setMaxWidth(420);
        setMaxHeight(USE_PREF_SIZE);
        setMouseTransparent(true);
        setVisible(false);
        setOpacity(0.0);

        icon.setIconSize(18);
        messageLabel.getStyleClass().add("sica-toast-label");
        messageLabel.setWrapText(true);

        getChildren().addAll(icon, messageLabel);

        StackPane.setAlignment(this, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(this, new Insets(0, 28, 46, 0));
    }

    public void mostrar(String mensaje, boolean exito) {
        if (activeAnimation != null) {
            activeAnimation.stop();
        }

        getStyleClass().removeAll("sica-toast-danger");
        messageLabel.getStyleClass().removeAll("sica-toast-label-danger");

        if (exito) {
            icon.setIconLiteral("mdi2c-check-circle");
            icon.setIconColor(Color.web("#15803d"));
        } else {
            getStyleClass().add("sica-toast-danger");
            messageLabel.getStyleClass().add("sica-toast-label-danger");
            icon.setIconLiteral("mdi2a-alert-circle");
            icon.setIconColor(Color.web("#dc2626"));
        }

        messageLabel.setText(mensaje);
        setVisible(true);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(200), this);
        fadeIn.setFromValue(0.0);
        fadeIn.setToValue(1.0);

        PauseTransition hold = new PauseTransition(Duration.seconds(3.8));

        FadeTransition fadeOut = new FadeTransition(Duration.millis(320), this);
        fadeOut.setFromValue(1.0);
        fadeOut.setToValue(0.0);
        fadeOut.setOnFinished(e -> setVisible(false));

        activeAnimation = new SequentialTransition(fadeIn, hold, fadeOut);
        activeAnimation.play();
    }

    public void detener() {
        if (activeAnimation != null) {
            activeAnimation.stop();
            activeAnimation = null;
        }
        setVisible(false);
    }
}
