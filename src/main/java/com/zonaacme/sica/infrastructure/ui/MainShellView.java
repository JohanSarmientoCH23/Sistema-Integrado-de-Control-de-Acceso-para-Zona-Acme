package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.sync.AforoObserver;
import com.zonaacme.sica.application.usecase.autorizacion.AutorizacionService;
import com.zonaacme.sica.config.AppConfig;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.AforoActual;
import com.zonaacme.sica.domain.entity.Rol;
import com.zonaacme.sica.domain.entity.Usuario;
import com.zonaacme.sica.domain.entity.VisitaPendiente;
import com.zonaacme.sica.infrastructure.ui.components.LiveTickerBar;
import com.zonaacme.sica.infrastructure.ui.components.ToastNotification;
import com.zonaacme.sica.infrastructure.ui.components.TopbarClockWidget;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import org.kordamp.ikonli.javafx.FontIcon;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * Layout principal de SICA con barra lateral RBAC dinámica, badges de conteo,
 * barra superior con reloj en vivo (America/Bogota), barra ticker inferior y toasts flotantes.
 */
public class MainShellView extends StackPane implements AforoObserver {

    private final SicaApplicationContext context;
    private final Usuario usuarioActual;
    private final Runnable onLogout;

    private final BorderPane shellLayout = new BorderPane();
    private final StackPane contentArea = new StackPane();
    private final List<Button> navButtons = new ArrayList<>();

    private final TopbarClockWidget clockWidget = new TopbarClockWidget();
    private final LiveTickerBar tickerBar = new LiveTickerBar();
    private final ToastNotification toastNotification = new ToastNotification();

    private Label badgePendientesNav;
    private Label badgeIncidentesNav;
    private FadeTransition syncDotPulse;
    private TranslateTransition sweepBarTransition;

    private final DashboardAforoView dashboardView;
    private final PorteriaControlAccesoView porteriaView;
    private final AprobacionesPendientesView aprobacionesView;
    private final PersonasEmpresasView personasEmpresasView;
    private final TokensQrView tokensQrView;
    private final IncidentesAuditoriaView incidentesAuditoriaView;

    public MainShellView(SicaApplicationContext context, Usuario usuarioActual, Runnable onLogout) {
        this.context = context;
        this.usuarioActual = usuarioActual;
        this.onLogout = onLogout;

        BiConsumer<String, Boolean> toastHandler = (msg, ok) -> Platform.runLater(() -> toastNotification.mostrar(msg, ok));

        this.dashboardView = new DashboardAforoView(context, toastHandler);
        this.porteriaView = new PorteriaControlAccesoView(context, toastHandler);
        this.aprobacionesView = new AprobacionesPendientesView(context, toastHandler);
        this.personasEmpresasView = new PersonasEmpresasView(context, toastHandler);
        this.tokensQrView = new TokensQrView(context, toastHandler);
        this.incidentesAuditoriaView = new IncidentesAuditoriaView(context, toastHandler);

        getStyleClass().add("sica-bg");

        VBox rightColumn = new VBox();
        rightColumn.setFillWidth(true);
        rightColumn.getStyleClass().add("sica-bg");
        VBox.setVgrow(contentArea, Priority.ALWAYS);
        rightColumn.getChildren().addAll(construirTopBar(), contentArea, tickerBar);

        shellLayout.setLeft(construirSidebarRbac());
        shellLayout.setCenter(rightColumn);

        getChildren().addAll(shellLayout, toastNotification);

        context.getSincronizadorEstadoService().suscribir(this);
        cargarConteoIncidentesAsync();

        if (!navButtons.isEmpty()) {
            navButtons.get(0).fire();
        }
    }

    private StackPane construirTopBar() {
        HBox topbar = new HBox(16);
        topbar.getStyleClass().add("sica-topbar");
        topbar.setAlignment(Pos.CENTER_LEFT);

        Label appName = new Label("Complejo Empresarial Zona Acme — Panel de Control SICA");
        appName.getStyleClass().add("sica-topbar-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        // Pill Sync en vivo con punto pulsante
        int pollingSec = AppConfig.getInstance().getPollingIntervalSeconds();
        Circle syncDot = new Circle(4, Color.web("#16a34a"));
        syncDotPulse = new FadeTransition(Duration.seconds(1.2), syncDot);
        syncDotPulse.setFromValue(1.0);
        syncDotPulse.setToValue(0.3);
        syncDotPulse.setAutoReverse(true);
        syncDotPulse.setCycleCount(Animation.INDEFINITE);
        syncDotPulse.play();

        Label syncText = new Label("Sync en vivo · " + pollingSec + " s");
        syncText.setStyle("-fx-text-fill: #166534; -fx-font-size: 12px; -fx-font-weight: 700;");
        HBox syncPill = new HBox(7, syncDot, syncText);
        syncPill.setAlignment(Pos.CENTER);
        syncPill.setMinWidth(Region.USE_PREF_SIZE);
        syncPill.getStyleClass().add("sica-sync-pill");

        String rolesStr = usuarioActual.getRoles() != null && !usuarioActual.getRoles().isEmpty()
                ? usuarioActual.getRoles().stream().map(Rol::getNombreRol).collect(Collectors.joining(", "))
                : "Operador";

        Label userBadge = new Label(usuarioActual.getNombre() + " · " + rolesStr);
        userBadge.getStyleClass().add("sica-topbar-user");
        userBadge.setMinWidth(Region.USE_PREF_SIZE);

        Button btnLogout = new Button("Cerrar sesión");
        btnLogout.getStyleClass().add("sica-btn-secondary");
        btnLogout.setMinWidth(Region.USE_PREF_SIZE);
        btnLogout.setOnAction(e -> ejecutarCierreSesion());

        clockWidget.setMinWidth(Region.USE_PREF_SIZE);
        topbar.getChildren().addAll(appName, spacer, clockWidget, syncPill, userBadge, btnLogout);

        // Línea de barrido sutil en el borde inferior del topbar
        Pane sweepTrack = new Pane();
        sweepTrack.setMaxHeight(3);
        sweepTrack.setPrefHeight(3);
        sweepTrack.setMouseTransparent(true);

        Region sweepHighlight = new Region();
        sweepHighlight.setPrefSize(220, 3);
        sweepHighlight.setStyle("-fx-background-color: linear-gradient(to right, transparent, #22c55e, transparent);");
        sweepTrack.getChildren().add(sweepHighlight);

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(sweepTrack.widthProperty());
        clip.heightProperty().set(3);
        sweepTrack.setClip(clip);

        sweepTrack.widthProperty().addListener((obs, oldW, newW) -> {
            if (sweepBarTransition != null) {
                sweepBarTransition.stop();
            }
            double width = newW.doubleValue();
            if (width > 100) {
                sweepBarTransition = new TranslateTransition(Duration.seconds(2.4), sweepHighlight);
                sweepBarTransition.setFromX(-240);
                sweepBarTransition.setToX(width + 40);
                sweepBarTransition.setInterpolator(Interpolator.LINEAR);
                sweepBarTransition.setCycleCount(Animation.INDEFINITE);
                sweepBarTransition.play();
            }
        });

        StackPane topbarWrapper = new StackPane(topbar, sweepTrack);
        StackPane.setAlignment(sweepTrack, Pos.BOTTOM_LEFT);
        return topbarWrapper;
    }

    private VBox construirSidebarRbac() {
        VBox sidebar = new VBox(5);
        sidebar.getStyleClass().add("sica-sidebar");
        sidebar.setMinWidth(232);
        sidebar.setPrefWidth(232);
        sidebar.setMaxWidth(232);

        VBox brandHeader = new VBox(2);
        brandHeader.setPadding(new Insets(0, 8, 18, 8));
        Label title = new Label("SICA 4FN");
        title.getStyleClass().add("sica-sidebar-title");
        Label sub = new Label("Arquitectura Hexagonal • Java 17");
        sub.getStyleClass().add("sica-sidebar-subtitle");
        brandHeader.getChildren().addAll(title, sub);

        sidebar.getChildren().add(brandHeader);

        AutorizacionService auth = context.getAutorizacionService();
        boolean esAdmin = auth.tieneRol(usuarioActual, "Superusuario")
                || auth.tieneRol(usuarioActual, "Administrador del Complejo");
        boolean esSupervisorSeg = auth.tieneRol(usuarioActual, "Supervisor de Seguridad");
        boolean esGuarda = auth.tieneRol(usuarioActual, "Guarda de Entrada Principal")
                || auth.tieneRol(usuarioActual, "Guarda de Parqueadero");
        boolean esRrhh = auth.tieneRol(usuarioActual, "Funcionario RRHH");
        boolean esGerente = auth.tieneRol(usuarioActual, "Gerente de Empresa");
        boolean esAuditor = auth.tieneRol(usuarioActual, "Auditor Externo");

        // 1. Dashboard y Aforo en Vivo (visible para todos los roles autenticados; acciones internas filtradas por RBAC)
        agregarBotonNavegacion(sidebar, "Dashboard & Aforo", "mdi2v-view-dashboard-outline", dashboardView, null);

        // 2. Portería / Control de Acceso (exclusivo de personal operativo de seguridad y administradores)
        if (esAdmin
                || esSupervisorSeg
                || esGuarda
                || auth.tienePermiso(usuarioActual, "registrar_visita_manual")) {
            agregarBotonNavegacion(sidebar, "Portería & Escáner QR", "mdi2q-qrcode-scan", porteriaView, null);
        }

        // 3. Aprobaciones Pendientes (exclusivo de RRHH, Gerentes de Empresa y Administradores; NO guardas ni supervisores)
        if (esAdmin
                || esRrhh
                || esGerente
                || auth.tienePermiso(usuarioActual, "aprobar_visita")
                || auth.tienePermiso(usuarioActual, "rechazar_visita")) {
            badgePendientesNav = crearBadgeSidebar();
            agregarBotonNavegacion(sidebar, "Aprobaciones Pendientes", "mdi2c-check-circle-outline", aprobacionesView, badgePendientesNav);
        }

        // 4. Personas y Empresas (Administradores, RRHH para altas/biometría, y Supervisor solo para bloqueo/consulta)
        if (esAdmin
                || esRrhh
                || esSupervisorSeg
                || auth.tienePermiso(usuarioActual, "crear_persona")
                || auth.tienePermiso(usuarioActual, "editar_persona")
                || auth.tienePermiso(usuarioActual, "bloquear_persona")
                || auth.tienePermiso(usuarioActual, "crear_empresa")) {
            agregarBotonNavegacion(sidebar, "Personas & Empresas", "mdi2a-account-group-outline", personasEmpresasView, null);
        }

        // 5. Tokens y Códigos QR (exclusivo de quienes gestionan/aprueban visitas: Admin, RRHH, Gerente)
        if (esAdmin
                || esRrhh
                || esGerente
                || auth.tienePermiso(usuarioActual, "aprobar_visita")) {
            agregarBotonNavegacion(sidebar, "Tokens & Códigos QR", "mdi2q-qrcode", tokensQrView, null);
        }

        // 6. Incidentes y Auditoría (Seguridad ve solo Incidentes; Admin y Auditor ven Incidentes + Bitácora)
        boolean puedeVerAuditoria = esAdmin || esAuditor || auth.tienePermiso(usuarioActual, "generar_reporte_auditoria");
        if (puedeVerAuditoria
                || esSupervisorSeg
                || esGuarda
                || auth.tienePermiso(usuarioActual, "reportar_incidente")
                || auth.tienePermiso(usuarioActual, "ver_incidentes")) {
            badgeIncidentesNav = crearBadgeSidebar();
            String etiquetaModulo = puedeVerAuditoria ? "Incidentes & Auditoría" : "Incidentes de Seguridad";
            agregarBotonNavegacion(sidebar, etiquetaModulo, "mdi2s-shield-outline", incidentesAuditoriaView, badgeIncidentesNav);
        }

        Region bottomSpacer = new Region();
        VBox.setVgrow(bottomSpacer, Priority.ALWAYS);
        Label footerLabel = new Label("Zona Acme • Aiven Cloud MySQL");
        footerLabel.getStyleClass().add("sica-sidebar-footer");
        footerLabel.setPadding(new Insets(8, 8, 2, 8));

        sidebar.getChildren().addAll(bottomSpacer, footerLabel);
        return sidebar;
    }

    private Label crearBadgeSidebar() {
        Label badge = new Label("0");
        badge.getStyleClass().add("sica-nav-badge");
        badge.setMinWidth(Region.USE_PREF_SIZE);
        badge.setVisible(false);
        badge.setManaged(false);
        return badge;
    }

    private void agregarBotonNavegacion(VBox sidebar, String texto, String iconLiteral, Node vistaDestino, Label badge) {
        Button btn = new Button();
        btn.getStyleClass().add("sica-nav-btn");
        btn.setMaxWidth(Double.MAX_VALUE);

        FontIcon icon = new FontIcon(iconLiteral);
        icon.setIconSize(18);
        icon.setIconColor(Color.web("#cfe3d6"));

        Label lblTexto = new Label(texto);
        lblTexto.setWrapText(true);
        lblTexto.setStyle("-fx-text-fill: inherit; -fx-font-size: 13.5px; -fx-font-weight: inherit;");

        HBox row = new HBox(11);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().addAll(icon, lblTexto);

        if (badge != null) {
            Region sp = new Region();
            HBox.setHgrow(sp, Priority.ALWAYS);
            row.getChildren().addAll(sp, badge);
        }

        btn.setGraphic(row);
        btn.setUserData(icon);

        btn.setOnAction(e -> {
            if (vistaDestino != porteriaView) {
                porteriaView.detenerCamara();
            }
            for (Button b : navButtons) {
                b.getStyleClass().removeAll("sica-nav-btn-active");
                if (!b.getStyleClass().contains("sica-nav-btn")) {
                    b.getStyleClass().add("sica-nav-btn");
                }
                if (b.getUserData() instanceof FontIcon fi) {
                    fi.setIconColor(Color.web("#cfe3d6"));
                }
            }
            btn.getStyleClass().removeAll("sica-nav-btn");
            btn.getStyleClass().add("sica-nav-btn-active");
            icon.setIconColor(Color.WHITE);
            contentArea.getChildren().setAll(vistaDestino);
        });

        navButtons.add(btn);
        sidebar.getChildren().add(btn);
    }

    @Override
    public void onEstadoActualizado(List<AforoActual> aforoActual, List<VisitaPendiente> visitasPendientes) {
        Platform.runLater(() -> {
            int numPendientes = visitasPendientes != null ? visitasPendientes.size() : 0;
            actualizarBadge(badgePendientesNav, numPendientes);
            tickerBar.actualizarEventos(aforoActual, visitasPendientes);
        });
    }

    private void cargarConteoIncidentesAsync() {
        if (badgeIncidentesNav == null) {
            return;
        }
        CompletableFuture.supplyAsync(() -> context.getIncidenteRepository().listarTodos().size())
                .thenAccept(total -> Platform.runLater(() -> actualizarBadge(badgeIncidentesNav, total)))
                .exceptionally(ex -> null);
    }

    private void actualizarBadge(Label badge, int count) {
        if (badge == null) {
            return;
        }
        if (count > 0) {
            badge.setText(String.valueOf(count));
            badge.setVisible(true);
            badge.setManaged(true);
        } else {
            badge.setVisible(false);
            badge.setManaged(false);
        }
    }

    private void ejecutarCierreSesion() {
        porteriaView.detenerCamara();
        dashboardView.detenerAnimaciones();
        tokensQrView.detenerAnimaciones();
        clockWidget.detener();
        tickerBar.detener();
        toastNotification.detener();
        if (syncDotPulse != null) {
            syncDotPulse.stop();
        }
        if (sweepBarTransition != null) {
            sweepBarTransition.stop();
        }
        context.getSincronizadorEstadoService().desuscribir(this);
        context.getSincronizadorEstadoService().desuscribir(dashboardView);
        context.getSincronizadorEstadoService().desuscribir(aprobacionesView);
        context.getSincronizadorEstadoService().detener();
        context.getSesionUsuario().cerrarSesion();
        onLogout.run();
    }
}
