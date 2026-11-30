package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.Usuario;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Vista de autenticación de SICA con verificación asíncrona del estado de conexión a Aiven Cloud.
 */
public class LoginView extends StackPane {

    private final SicaApplicationContext context;
    private final Consumer<Usuario> onLoginSuccess;

    private final TextField emailField = new TextField();
    private final PasswordField passwordField = new PasswordField();
    private final Label errorLabel = new Label();
    private final Label dbStatusBadge = new Label("Verificando Aiven MySQL...");
    private final Button loginButton = new Button("Iniciar Sesión en SICA");
    private final ProgressIndicator spinner = new ProgressIndicator();

    public LoginView(SicaApplicationContext context, Consumer<Usuario> onLoginSuccess) {
        this.context = context;
        this.onLoginSuccess = onLoginSuccess;

        getStyleClass().add("sica-login-bg");
        construirInterfaz();
        verificarEstadoAivenAsync();
    }

    private void construirInterfaz() {
        VBox card = new VBox(16);
        card.getStyleClass().add("sica-card");
        card.setMaxWidth(430);
        card.setMaxHeight(490);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setPadding(new Insets(32));

        // Branding
        HBox brandBox = new HBox(12);
        brandBox.setAlignment(Pos.CENTER_LEFT);
        FontIcon shieldIcon = new FontIcon("mdi2s-shield-check");
        shieldIcon.setIconSize(40);
        shieldIcon.setIconColor(Color.web("#15803d"));

        VBox titleBox = new VBox(2);
        Label titleLabel = new Label("SICA 4FN — Zona Acme");
        titleLabel.setStyle("-fx-font-size: 22px; -fx-font-weight: 800; -fx-text-fill: #14532d;");
        Label subtitleLabel = new Label("Sistema Integrado de Control de Acceso");
        subtitleLabel.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(titleLabel, subtitleLabel);
        brandBox.getChildren().addAll(shieldIcon, titleBox);

        // Indicador de conexión Aiven
        dbStatusBadge.getStyleClass().add("sica-badge-warning");

        // Campos de formulario
        VBox emailBox = new VBox(6);
        Label emailLbl = new Label("Correo electrónico corporativo");
        emailLbl.getStyleClass().add("sica-field-label");
        emailField.setPromptText("admin@zonaacme.com");
        emailField.setText("admin@zonaacme.com");
        emailBox.getChildren().addAll(emailLbl, emailField);

        VBox passBox = new VBox(6);
        Label passLbl = new Label("Contraseña");
        passLbl.getStyleClass().add("sica-field-label");
        passwordField.setPromptText("••••••••••••");
        passwordField.setText("$2a$10$hash...");
        passBox.getChildren().addAll(passLbl, passwordField);

        // Mensaje de error
        errorLabel.getStyleClass().add("sica-badge-danger");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(Double.MAX_VALUE);
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        // Botón de ingreso
        loginButton.getStyleClass().add("sica-btn-primary");
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setPrefHeight(42);
        FontIcon loginIcon = new FontIcon("mdi2l-login");
        loginIcon.setIconSize(18);
        loginIcon.setIconColor(Color.WHITE);
        loginButton.setGraphic(loginIcon);

        spinner.setMaxSize(22, 22);
        spinner.setVisible(false);
        spinner.setManaged(false);

        HBox actionBox = new HBox(10, loginButton, spinner);
        actionBox.setAlignment(Pos.CENTER);

        Label hintLabel = new Label("Credenciales demo Aiven: admin@zonaacme.com / cruiz@seguridad.com / jdiaz@seguridad.com");
        hintLabel.setWrapText(true);
        hintLabel.setStyle("-fx-font-size: 11px; -fx-text-fill: #5b6670;");

        loginButton.setOnAction(e -> ejecutarAutenticacionAsync());
        passwordField.setOnAction(e -> ejecutarAutenticacionAsync());
        emailField.setOnAction(e -> ejecutarAutenticacionAsync());

        card.getChildren().addAll(
                brandBox,
                dbStatusBadge,
                emailBox,
                passBox,
                errorLabel,
                actionBox,
                hintLabel
        );

        getChildren().add(card);
    }

    private void verificarEstadoAivenAsync() {
        CompletableFuture.supplyAsync(() -> context.getConnectionPool().isHealthy())
                .thenAccept(healthy -> Platform.runLater(() -> {
                    dbStatusBadge.getStyleClass().removeAll("sica-badge-warning", "sica-badge-success", "sica-badge-danger");
                    if (Boolean.TRUE.equals(healthy)) {
                        dbStatusBadge.setText("● Conectado a Aiven MySQL 8.4 (SSL)");
                        dbStatusBadge.getStyleClass().add("sica-badge-success");
                    } else {
                        dbStatusBadge.setText("● Sin conexión a Aiven MySQL (Revise config.properties)");
                        dbStatusBadge.getStyleClass().add("sica-badge-danger");
                    }
                }));
    }

    private void ejecutarAutenticacionAsync() {
        String email = emailField.getText();
        String password = passwordField.getText();

        ocultarError();
        setCargando(true);

        CompletableFuture.supplyAsync(() -> context.getAutenticarUsuarioUseCase().autenticar(email, password))
                .whenComplete((usuario, error) -> Platform.runLater(() -> {
                    setCargando(false);
                    if (error != null) {
                        Throwable causa = error.getCause() != null ? error.getCause() : error;
                        mostrarError(causa.getMessage());
                    } else if (usuario != null) {
                        context.getSincronizadorEstadoService().iniciar();
                        onLoginSuccess.accept(usuario);
                    }
                }));
    }

    private void setCargando(boolean cargando) {
        loginButton.setDisable(cargando);
        emailField.setDisable(cargando);
        passwordField.setDisable(cargando);
        spinner.setVisible(cargando);
        spinner.setManaged(cargando);
    }

    private void mostrarError(String mensaje) {
        errorLabel.setText(mensaje != null ? mensaje : "Error de autenticación.");
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void ocultarError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }
}
