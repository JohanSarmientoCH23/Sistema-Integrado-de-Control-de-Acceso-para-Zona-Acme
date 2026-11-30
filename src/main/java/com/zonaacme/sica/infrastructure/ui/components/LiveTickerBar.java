package com.zonaacme.sica.infrastructure.ui.components;

import com.zonaacme.sica.domain.entity.AforoActual;
import com.zonaacme.sica.domain.entity.VisitaPendiente;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Barra ticker inferior de eventos en vivo del Complejo Empresarial Zona Acme.
 * Se pausa al pasar el cursor y se detiene limpiamente al cerrar sesión.
 */
public class LiveTickerBar extends StackPane {

    private static final DateTimeFormatter FMT_HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final Label tickerLabel = new Label("● SICA 4FN en vivo · Sincronización multi-PC activa con Aiven Cloud MySQL");
    private final HBox track = new HBox(tickerLabel);
    private TranslateTransition scrollTransition;

    public LiveTickerBar() {
        getStyleClass().add("sica-ticker-bar");
        setAlignment(Pos.CENTER_LEFT);

        tickerLabel.getStyleClass().add("sica-ticker-text");
        track.setAlignment(Pos.CENTER_LEFT);
        track.setPadding(new javafx.geometry.Insets(0, 24, 0, 24));
        getChildren().add(track);

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        widthProperty().addListener((obs, oldW, newW) -> reiniciarAnimacion());
        setOnMouseEntered(e -> {
            if (scrollTransition != null) {
                scrollTransition.pause();
            }
        });
        setOnMouseExited(e -> {
            if (scrollTransition != null) {
                scrollTransition.play();
            }
        });
    }

    public void actualizarEventos(List<AforoActual> aforoActual, List<VisitaPendiente> pendientes) {
        StringBuilder sb = new StringBuilder();
        int totalEnSitio = aforoActual != null ? aforoActual.size() : 0;
        int totalPend = pendientes != null ? pendientes.size() : 0;

        if (aforoActual != null && !aforoActual.isEmpty()) {
            int limite = Math.min(5, aforoActual.size());
            for (int i = 0; i < limite; i++) {
                AforoActual item = aforoActual.get(i);
                String hora = item.fechaEntrada() != null ? item.fechaEntrada().format(FMT_HHMM) : "--:--";
                sb.append(i == 0 ? "● " : "   ◆   ")
                  .append(hora).append(" ")
                  .append(item.nombrePersona())
                  .append(" · ")
                  .append(item.metodoIngreso() != null ? item.metodoIngreso() : "Ingreso");
            }
            sb.append("   ◆   ");
        } else {
            sb.append("● Sin personas registradas actualmente en sitio   ◆   ");
        }

        sb.append("Aforo actual: ").append(totalEnSitio).append(totalEnSitio == 1 ? " persona" : " personas")
          .append("   ◆   ")
          .append(totalPend).append(totalPend == 1 ? " solicitud pendiente" : " solicitudes pendientes")
          .append("   ◆   Zona Acme · Aiven Cloud MySQL");

        tickerLabel.setText(sb.toString());
        reiniciarAnimacion();
    }

    private void reiniciarAnimacion() {
        detener();
        double anchoContenedor = getWidth() > 100 ? getWidth() : 1048;
        double anchoTexto = Math.max(600, tickerLabel.getText().length() * 6.8);

        track.setTranslateX(anchoContenedor);
        double distancia = anchoContenedor + anchoTexto;
        double segundos = Math.max(18.0, distancia / 55.0);

        scrollTransition = new TranslateTransition(Duration.seconds(segundos), track);
        scrollTransition.setFromX(anchoContenedor);
        scrollTransition.setToX(-anchoTexto);
        scrollTransition.setInterpolator(Interpolator.LINEAR);
        scrollTransition.setCycleCount(Animation.INDEFINITE);
        scrollTransition.play();
    }

    public void detener() {
        if (scrollTransition != null) {
            scrollTransition.stop();
            scrollTransition = null;
        }
    }
}
