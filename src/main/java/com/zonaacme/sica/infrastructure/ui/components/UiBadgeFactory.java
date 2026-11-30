package com.zonaacme.sica.infrastructure.ui.components;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.StrokeLineCap;

/**
 * Fábrica de badges semánticos (pills), avatares circulares con iniciales y sparklines KPI.
 */
public final class UiBadgeFactory {

    private static final String[] AVATAR_PALETTE = {
            "#8c2d5c", "#2c7a3b", "#8a6d20", "#4b3896",
            "#96332c", "#5e358c", "#1d6b7a", "#2b5c8f"
    };

    private UiBadgeFactory() {
    }

    public static Label crearBadgeTipoPersona(String tipo) {
        String texto = (tipo != null && !tipo.isBlank()) ? tipo : "Sin tipo";
        Label badge = new Label(texto);
        String lower = texto.toLowerCase();
        if (lower.contains("trabajador") || lower.contains("empleado")) {
            badge.getStyleClass().add("sica-badge-info");
        } else if (lower.contains("invitado") || lower.contains("visitante")) {
            badge.getStyleClass().add("sica-badge-warning");
        } else {
            badge.getStyleClass().add("sica-badge-neutral");
        }
        return badge;
    }

    public static Label crearBadgeEstadoAcceso(String estado) {
        String texto = (estado != null && !estado.isBlank()) ? estado : "Desconocido";
        Label badge = new Label("● " + texto);
        String lower = texto.toLowerCase();
        if (lower.contains("activo")) {
            badge.getStyleClass().add("sica-badge-success");
        } else if (lower.contains("prohib") || lower.contains("bloque") || lower.contains("suspend")) {
            badge.getStyleClass().add("sica-badge-danger");
        } else {
            badge.getStyleClass().add("sica-badge-warning");
        }
        return badge;
    }

    public static Label crearBadgeBiometria(String vector) {
        if (vector == null || vector.isBlank()) {
            Label badge = new Label("Sin enrolar");
            badge.getStyleClass().add("sica-badge-neutral");
            return badge;
        }
        int commas = vector.length() - vector.replace(",", "").length();
        boolean esReal = commas > 20;
        Label badge = new Label(esReal ? "Rostro 256D" : "Vector 4D");
        badge.getStyleClass().add(esReal ? "sica-badge-success" : "sica-badge-info");
        return badge;
    }

    public static HBox crearCeldaAvatarNombre(String nombreCompleto) {
        String nombre = (nombreCompleto != null && !nombreCompleto.isBlank()) ? nombreCompleto.trim() : "Usuario";
        String iniciales = extraerIniciales(nombre);
        String colorHex = AVATAR_PALETTE[Math.abs(nombre.hashCode()) % AVATAR_PALETTE.length];

        Circle circle = new Circle(14, Color.web(colorHex));
        Label initLbl = new Label(iniciales);
        initLbl.setStyle("-fx-text-fill: #ffffff; -fx-font-size: 11px; -fx-font-weight: 700;");
        StackPane avatar = new StackPane(circle, initLbl);
        avatar.setMinSize(28, 28);
        avatar.setMaxSize(28, 28);

        Label nameLbl = new Label(nombre);
        nameLbl.setStyle("-fx-text-fill: #1f2937; -fx-font-size: 13px; -fx-font-weight: 500;");

        HBox row = new HBox(10, avatar, nameLbl);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    public static Polyline crearSparkline(String strokeHex) {
        Polyline line = new Polyline(
                0.0, 28.0,
                12.0, 22.0,
                24.0, 25.0,
                36.0, 14.0,
                48.0, 18.0,
                60.0, 8.0,
                72.0, 12.0,
                90.0, 3.0
        );
        line.setFill(null);
        line.setStroke(Color.web(strokeHex));
        line.setStrokeWidth(2.4);
        line.setStrokeLineCap(StrokeLineCap.ROUND);
        return line;
    }

    private static String extraerIniciales(String nombre) {
        String[] partes = nombre.split("\\s+");
        if (partes.length == 0) {
            return "U";
        }
        if (partes.length == 1) {
            return partes[0].substring(0, Math.min(2, partes[0].length())).toUpperCase();
        }
        return (partes[0].substring(0, 1) + partes[partes.length - 1].substring(0, 1)).toUpperCase();
    }
}
