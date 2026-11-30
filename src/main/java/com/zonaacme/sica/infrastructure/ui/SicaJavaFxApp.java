package com.zonaacme.sica.infrastructure.ui;

import atlantafx.base.theme.PrimerLight;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.Usuario;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.stage.Stage;

import java.io.InputStream;
import java.net.URL;

/**
 * Aplicación principal JavaFX de SICA (Sistema Integrado de Control de Acceso para Zona Acme).
 */
public class SicaJavaFxApp extends Application {

    private static final String[] FUENTES_INTER = {
            "fonts/Inter-Regular.ttf",
            "fonts/Inter-SemiBold.ttf",
            "fonts/Inter-Bold.ttf",
            "fonts/Inter-ExtraBold.ttf"
    };

    private SicaApplicationContext context;
    private Stage primaryStage;
    private Scene mainScene;

    public static void launchApp(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        this.primaryStage = stage;
        cargarFuentesCorporativas();
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());

        this.context = new SicaApplicationContext();

        LoginView loginView = crearLoginView();
        this.mainScene = new Scene(loginView, 1280, 820);
        cargarHojaEstilosCorporativa(this.mainScene);

        stage.setTitle("SICA — Sistema Integrado de Control de Acceso (Complejo Empresarial Zona Acme)");
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setScene(this.mainScene);
        stage.show();
    }

    private void cargarFuentesCorporativas() {
        ClassLoader cl = SicaJavaFxApp.class.getClassLoader();
        for (String ruta : FUENTES_INTER) {
            try (InputStream is = cl.getResourceAsStream(ruta)) {
                if (is != null) {
                    Font.loadFont(is, 14);
                }
            } catch (Exception ignored) {
                // Fallback automático a Segoe UI / System definido en sica-theme.css
            }
        }
    }

    private LoginView crearLoginView() {
        return new LoginView(context, this::navegarAMainShell);
    }

    private void navegarAMainShell(Usuario usuarioAutenticado) {
        MainShellView shellView = new MainShellView(
                context,
                usuarioAutenticado,
                () -> mainScene.setRoot(crearLoginView())
        );
        mainScene.setRoot(shellView);
    }

    private void cargarHojaEstilosCorporativa(Scene scene) {
        URL cssUrl = SicaJavaFxApp.class.getClassLoader().getResource("css/sica-theme.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
    }

    @Override
    public void stop() {
        if (context != null) {
            context.shutdown();
        }
        Platform.exit();
    }
}
