package com.zonaacme.sica.infrastructure.ui;

import com.zonaacme.sica.application.usecase.autorizacion.AutorizacionService;
import com.zonaacme.sica.application.usecase.persona.GestionarPersonaUseCase;
import com.zonaacme.sica.config.SicaApplicationContext;
import com.zonaacme.sica.domain.entity.ContactoEmpresa;
import com.zonaacme.sica.domain.entity.Empresa;
import com.zonaacme.sica.domain.entity.PerfilCompleto;
import com.zonaacme.sica.domain.entity.PerfilPersona;
import com.zonaacme.sica.domain.entity.Persona;
import com.zonaacme.sica.domain.entity.Usuario;
import com.zonaacme.sica.infrastructure.ui.components.UiBadgeFactory;
import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * Módulo de Gestión de Personas (vw_perfiles_completos), Enrolamiento Biométrico Facial (Cámara / Foto)
 * y Empresas en 4FN.
 */
public class PersonasEmpresasView extends VBox {

    private final SicaApplicationContext context;
    private final BiConsumer<String, Boolean> onToast;

    private final ObservableList<PerfilCompleto> listaPerfiles = FXCollections.observableArrayList();
    private final FilteredList<PerfilCompleto> perfilesFiltrados = new FilteredList<>(listaPerfiles, p -> true);
    private final ObservableList<Empresa> listaEmpresas = FXCollections.observableArrayList();

    private final ComboBox<Empresa> comboEmpresaPersona = new ComboBox<>(listaEmpresas);
    private final ComboBox<Empresa> comboEmpresaContacto = new ComboBox<>(listaEmpresas);
    private TableView<PerfilCompleto> tablaPersonas;

    public PersonasEmpresasView(SicaApplicationContext context) {
        this(context, null);
    }

    public PersonasEmpresasView(SicaApplicationContext context, BiConsumer<String, Boolean> onToast) {
        this.context = context;
        this.onToast = onToast;

        setSpacing(14);
        setPadding(new Insets(22, 28, 18, 28));
        getStyleClass().add("sica-bg");

        configurarConvertidoresEmpresa();
        construirVista();
        recargarTodoAsync();
    }

    private void configurarConvertidoresEmpresa() {
        StringConverter<Empresa> converter = new StringConverter<>() {
            @Override
            public String toString(Empresa empresa) {
                return empresa != null ? (empresa.getId() + " - " + empresa.getNombre()) : "";
            }
            @Override
            public Empresa fromString(String string) {
                return null;
            }
        };
        comboEmpresaPersona.setConverter(converter);
        comboEmpresaContacto.setConverter(converter);
        comboEmpresaPersona.setMaxWidth(Double.MAX_VALUE);
        comboEmpresaContacto.setMaxWidth(Double.MAX_VALUE);
    }

    private void construirVista() {
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox titleBox = new VBox(2);
        Label title = new Label("Directorio de personas, biometría y empresas");
        title.getStyleClass().add("sica-section-title");
        Label subtitle = new Label("Administración de trabajadores, invitados, contratistas, enrolamiento biométrico y estados de acceso");
        subtitle.getStyleClass().add("sica-section-subtitle");
        titleBox.getChildren().addAll(title, subtitle);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button btnRefrescar = new Button("Recargar directorio");
        btnRefrescar.getStyleClass().add("sica-btn-secondary");
        FontIcon refreshIcon = new FontIcon("mdi2r-refresh");
        refreshIcon.setIconSize(15);
        refreshIcon.setIconColor(Color.web("#15803d"));
        btnRefrescar.setGraphic(refreshIcon);
        btnRefrescar.setOnAction(e -> {
            recargarTodoAsync();
            notificar("Directorio actualizado desde Aiven MySQL.", true);
        });

        header.getChildren().addAll(titleBox, spacer, btnRefrescar);

        TabPane tabPane = new TabPane();
        tabPane.getStyleClass().add("sica-tab-pane");
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        Tab tabPersonas = new Tab("Personas y estado de acceso", construirTabPersonas());
        Tab tabEmpresas = new Tab("Empresas y contactos corporativos", construirTabEmpresas());

        tabPane.getTabs().addAll(tabPersonas, tabEmpresas);
        getChildren().addAll(header, tabPane);
    }

    @SuppressWarnings("unchecked")
    private VBox construirTabPersonas() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(14, 0, 0, 0));

        // Formulario nueva persona + Barra de enrolamiento biométrico
        VBox formCard = new VBox(12);
        formCard.getStyleClass().add("sica-card");

        Label formTitle = new Label("Registrar nueva persona");
        formTitle.getStyleClass().add("sica-card-title");

        TextField nombreField = new TextField();
        nombreField.setPromptText("Nombre y apellido");
        TextField docField = new TextField();
        docField.setPromptText("Número de documento");
        TextField vectorField = new TextField();
        vectorField.setPromptText("[0.12, -0.4, ...] (opcional o extraído con cámara/foto)");

        ComboBox<String> tipoCombo = new ComboBox<>();
        tipoCombo.getItems().addAll("1 - Trabajador", "2 - Invitado", "3 - Contratista", "4 - Proveedor", "5 - Auditor");
        tipoCombo.setValue("1 - Trabajador");
        tipoCombo.setMaxWidth(Double.MAX_VALUE);

        Button btnGuardarPersona = new Button("Registrar persona");
        btnGuardarPersona.getStyleClass().add("sica-btn-primary");
        btnGuardarPersona.setPrefHeight(38);
        btnGuardarPersona.setOnAction(e -> {
            Empresa emp = comboEmpresaPersona.getValue();
            if (emp == null) {
                notificar("Seleccione una empresa para el perfil.", false);
                return;
            }
            int tipoId = Integer.parseInt(tipoCombo.getValue().substring(0, 1));
            Persona nueva = new Persona(0, nombreField.getText(), docField.getText(), "url/foto_default.jpg", vectorField.getText());
            PerfilPersona perfil = new PerfilPersona(0, 0, emp.getId(), tipoId, null, GestionarPersonaUseCase.ESTADO_ACCESO_ACTIVO_ID, "Activo");

            Usuario operador = context.getSesionUsuario().getUsuarioActual();
            CompletableFuture.supplyAsync(() -> context.getGestionarPersonaUseCase().registrarPersona(operador, nueva, perfil))
                    .whenComplete((guardada, err) -> Platform.runLater(() -> {
                        if (err != null) {
                            Throwable causa = err.getCause() != null ? err.getCause() : err;
                            notificar("Error: " + causa.getMessage(), false);
                        } else {
                            nombreField.clear();
                            docField.clear();
                            vectorField.clear();
                            notificar("Persona registrada: " + guardada.getNombre(), true);
                            recargarTodoAsync();
                        }
                    }));
        });

        HBox row1 = new HBox(12,
                crearCampo("Nombre completo", nombreField),
                crearCampo("Documento", docField),
                crearCampo("Empresa", comboEmpresaPersona),
                crearCampo("Tipo", tipoCombo)
        );

        HBox row2 = new HBox(12, crearCampo("Vector biométrico (JSON, opcional)", vectorField), btnGuardarPersona);
        row2.setAlignment(Pos.BOTTOM_LEFT);

        // Barra de Enrolamiento Biométrico (conserva captura cámara y foto)
        HBox enrolarBar = new HBox(10);
        enrolarBar.setAlignment(Pos.CENTER_LEFT);
        enrolarBar.setStyle("-fx-border-color: #e2e8e4; -fx-border-width: 1px 0 0 0; -fx-padding: 10px 0 0 0;");

        Label enrolarLbl = new Label("Enrolar biometría (fila seleccionada o nueva):");
        enrolarLbl.getStyleClass().add("sica-field-label");

        Button btnCapturarCamara = new Button("Capturar rostro con cámara");
        btnCapturarCamara.getStyleClass().addAll("sica-btn-primary", "sica-btn-sm");
        btnCapturarCamara.setOnAction(e -> enrolarRostroConCamaraAsync(vectorField));

        Button btnCargarFoto = new Button("Cargar foto (.jpg/.png)");
        btnCargarFoto.getStyleClass().addAll("sica-btn-secondary", "sica-btn-sm");
        btnCargarFoto.setOnAction(e -> enrolarRostroDesdeFoto(vectorField));

        enrolarBar.getChildren().addAll(enrolarLbl, btnCapturarCamara, btnCargarFoto);

        formCard.getChildren().addAll(formTitle, row1, row2, enrolarBar);

        // Tabla de perfiles completos
        VBox tableCard = new VBox(12);
        tableCard.getStyleClass().add("sica-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        TextField buscador = new TextField();
        buscador.setPromptText("Filtrar por nombre, documento, empresa o estado...");
        buscador.textProperty().addListener((obs, oldV, newV) -> {
            String term = newV != null ? newV.trim().toLowerCase() : "";
            perfilesFiltrados.setPredicate(p -> {
                if (term.isEmpty()) return true;
                return (p.nombrePersona() != null && p.nombrePersona().toLowerCase().contains(term))
                        || (p.documentoIdentidad() != null && p.documentoIdentidad().toLowerCase().contains(term))
                        || (p.nombreEmpresa() != null && p.nombreEmpresa().toLowerCase().contains(term))
                        || (p.estadoAcceso() != null && p.estadoAcceso().toLowerCase().contains(term));
            });
        });

        tablaPersonas = new TableView<>(perfilesFiltrados);
        tablaPersonas.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(tablaPersonas, Priority.ALWAYS);

        TableColumn<PerfilCompleto, String> colDoc = new TableColumn<>("Documento");
        colDoc.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().documentoIdentidad()));

        TableColumn<PerfilCompleto, String> colNombre = new TableColumn<>("Nombre");
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().nombrePersona()));
        colNombre.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : UiBadgeFactory.crearCeldaAvatarNombre(item));
            }
        });

        TableColumn<PerfilCompleto, String> colEmpresa = new TableColumn<>("Empresa");
        colEmpresa.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().nombreEmpresa()));

        TableColumn<PerfilCompleto, String> colTipo = new TableColumn<>("Tipo");
        colTipo.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().tipoPersona()));
        colTipo.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : UiBadgeFactory.crearBadgeTipoPersona(item));
            }
        });

        TableColumn<PerfilCompleto, String> colBio = new TableColumn<>("Biometría");
        colBio.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().vectorBiometrico()));
        colBio.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : UiBadgeFactory.crearBadgeBiometria(item));
            }
        });

        TableColumn<PerfilCompleto, String> colEstado = new TableColumn<>("Estado de acceso");
        colEstado.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().estadoAcceso()));
        colEstado.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty || item == null ? null : UiBadgeFactory.crearBadgeEstadoAcceso(item));
            }
        });

        TableColumn<PerfilCompleto, Void> colAccion = new TableColumn<>("Control");
        colAccion.setCellFactory(param -> new TableCell<>() {
            private final Button btnToggle = new Button();
            {
                btnToggle.setOnAction(e -> {
                    PerfilCompleto perfil = getTableView().getItems().get(getIndex());
                    alternarEstadoAccesoAsync(perfil);
                });
            }
            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                } else {
                    PerfilCompleto perfil = getTableView().getItems().get(getIndex());
                    boolean esActivo = "Activo".equalsIgnoreCase(perfil.estadoAcceso());
                    btnToggle.setText(esActivo ? "Bloquear" : "Reactivar");
                    btnToggle.getStyleClass().removeAll("sica-btn-danger-outline", "sica-btn-secondary", "sica-btn-sm");
                    btnToggle.getStyleClass().addAll(esActivo ? "sica-btn-danger-outline" : "sica-btn-secondary", "sica-btn-sm");
                    setGraphic(btnToggle);
                }
            }
        });

        tablaPersonas.getColumns().addAll(colDoc, colNombre, colEmpresa, colTipo, colBio, colEstado);
        if (puedeBloquearPersonas()) {
            tablaPersonas.getColumns().add(colAccion);
        }
        tableCard.getChildren().addAll(buscador, tablaPersonas);

        if (puedeCrearOEditarPersonas()) {
            root.getChildren().add(formCard);
        }
        root.getChildren().add(tableCard);
        return root;
    }

    private VBox crearCampo(String label, javafx.scene.Node control) {
        VBox box = new VBox(4);
        HBox.setHgrow(box, Priority.ALWAYS);
        Label lbl = new Label(label);
        lbl.getStyleClass().add("sica-field-label");
        box.getChildren().addAll(lbl, control);
        return box;
    }

    private void enrolarRostroConCamaraAsync(TextField vectorField) {
        PerfilCompleto seleccionado = tablaPersonas != null ? tablaPersonas.getSelectionModel().getSelectedItem() : null;
        notificar("Capturando rostro desde cámara física...", true);

        CompletableFuture.supplyAsync(() -> {
            boolean estabaActiva = context.getCamaraPort().estaActiva();
            try {
                if (!estabaActiva && !context.getCamaraPort().iniciar(0)) {
                    throw new IllegalStateException("No se detectó cámara física disponible. Use 'Cargar foto (.jpg/.png)'.");
                }
                if (!estabaActiva) {
                    // Descartar primeros frames oscuros mientras la webcam estabiliza exposición
                    for (int i = 0; i < 5; i++) {
                        context.getCamaraPort().capturarFrame();
                        try { Thread.sleep(100); } catch (InterruptedException ignored) {}
                    }
                }
                Optional<BufferedImage> optFrame = context.getCamaraPort().capturarFrame();
                if (optFrame.isEmpty()) {
                    throw new IllegalStateException("No fue posible obtener un cuadro de video desde la cámara.");
                }
                Optional<String> optVector = context.getBiometriaFacialPort().extraerVectorFacialJson(optFrame.get());
                if (optVector.isEmpty()) {
                    throw new IllegalStateException("No se detectó un rostro con contraste válido frente a la cámara.");
                }
                String vectorJson = optVector.get();
                if (seleccionado != null) {
                    Usuario operador = context.getSesionUsuario().getUsuarioActual();
                    context.getGestionarPersonaUseCase().actualizarBiometriaPersona(operador, seleccionado.personaId(), vectorJson);
                }
                return vectorJson;
            } finally {
                if (!estabaActiva && !context.getEscaneoQrContinuoService().estaEjecutando()) {
                    context.getCamaraPort().detener();
                }
            }
        }).whenComplete((vectorJson, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                notificar("Error en captura biométrica: " + causa.getMessage(), false);
            } else {
                vectorField.setText(vectorJson);
                if (seleccionado != null) {
                    notificar("Biometría facial (256D) actualizada para " + seleccionado.nombrePersona(), true);
                    recargarTodoAsync();
                } else {
                    notificar("Vector facial (256D) cargado en el formulario.", true);
                }
            }
        }));
    }

    private void enrolarRostroDesdeFoto(TextField vectorField) {
        PerfilCompleto seleccionado = tablaPersonas != null ? tablaPersonas.getSelectionModel().getSelectedItem() : null;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar Fotografía de Rostro (.jpg / .png)");
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter("Imágenes (*.jpg, *.jpeg, *.png)", "*.jpg", "*.jpeg", "*.png")
        );
        File file = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }

        CompletableFuture.supplyAsync(() -> {
            try {
                BufferedImage img = ImageIO.read(file);
                if (img == null) {
                    throw new IllegalArgumentException("El archivo seleccionado no es una imagen válida.");
                }
                Optional<String> optVector = context.getBiometriaFacialPort().extraerVectorFacialJson(img);
                if (optVector.isEmpty()) {
                    throw new IllegalStateException("La imagen no presenta una región facial con contraste suficiente.");
                }
                String vectorJson = optVector.get();
                if (seleccionado != null) {
                    Usuario operador = context.getSesionUsuario().getUsuarioActual();
                    context.getGestionarPersonaUseCase().actualizarBiometriaPersona(operador, seleccionado.personaId(), vectorJson);
                }
                return vectorJson;
            } catch (Exception ex) {
                throw new RuntimeException(ex.getMessage(), ex);
            }
        }).whenComplete((vectorJson, err) -> Platform.runLater(() -> {
            if (err != null) {
                Throwable causa = err.getCause() != null ? err.getCause() : err;
                notificar("Error al procesar foto: " + causa.getMessage(), false);
            } else {
                vectorField.setText(vectorJson);
                if (seleccionado != null) {
                    notificar("Biometría facial desde foto guardada para " + seleccionado.nombrePersona(), true);
                    recargarTodoAsync();
                } else {
                    notificar("Vector facial desde foto cargado en el formulario.", true);
                }
            }
        }));
    }

    @SuppressWarnings("unchecked")
    private VBox construirTabEmpresas() {
        VBox root = new VBox(14);
        root.setPadding(new Insets(14, 0, 0, 0));

        HBox formsRow = new HBox(14);

        // Crear Empresa
        VBox crearEmpCard = new VBox(10);
        crearEmpCard.getStyleClass().add("sica-card");
        HBox.setHgrow(crearEmpCard, Priority.ALWAYS);
        Label empTitle = new Label("Registrar nueva empresa");
        empTitle.getStyleClass().add("sica-card-title");
        TextField nombreEmpresaField = new TextField();
        nombreEmpresaField.setPromptText("Razón social / nombre de la empresa");
        Button btnCrearEmpresa = new Button("Crear empresa");
        btnCrearEmpresa.getStyleClass().add("sica-btn-primary");
        btnCrearEmpresa.setOnAction(e -> {
            Usuario operador = context.getSesionUsuario().getUsuarioActual();
            Empresa nueva = new Empresa(0, nombreEmpresaField.getText(), List.of());
            CompletableFuture.supplyAsync(() -> context.getGestionarEmpresaUseCase().crearEmpresa(operador, nueva))
                    .whenComplete((guardada, err) -> Platform.runLater(() -> {
                        if (err != null) {
                            Throwable causa = err.getCause() != null ? err.getCause() : err;
                            notificar("Error: " + causa.getMessage(), false);
                        } else {
                            nombreEmpresaField.clear();
                            notificar("Empresa creada: " + guardada.getNombre(), true);
                            recargarTodoAsync();
                        }
                    }));
        });
        HBox empInputRow = new HBox(10, nombreEmpresaField, btnCrearEmpresa);
        HBox.setHgrow(nombreEmpresaField, Priority.ALWAYS);
        crearEmpCard.getChildren().addAll(empTitle, empInputRow);

        // Registrar Contacto Corporativo 4FN
        VBox contactoCard = new VBox(10);
        contactoCard.getStyleClass().add("sica-card");
        HBox.setHgrow(contactoCard, Priority.ALWAYS);
        Label contTitle = new Label("Agregar contacto corporativo (4FN)");
        contTitle.getStyleClass().add("sica-card-title");
        TextField nombreContactoField = new TextField();
        nombreContactoField.setPromptText("Nombre contacto");
        TextField cargoField = new TextField();
        cargoField.setPromptText("Cargo");
        TextField telField = new TextField();
        telField.setPromptText("Teléfono");
        TextField emailField = new TextField();
        emailField.setPromptText("Correo electrónico");
        Button btnGuardarContacto = new Button("Guardar contacto");
        btnGuardarContacto.getStyleClass().add("sica-btn-secondary");
        btnGuardarContacto.setOnAction(e -> {
            Empresa emp = comboEmpresaContacto.getValue();
            if (emp == null) {
                notificar("Seleccione una empresa.", false);
                return;
            }
            ContactoEmpresa c = new ContactoEmpresa(
                    0,
                    emp.getId(),
                    nombreContactoField.getText(),
                    cargoField.getText(),
                    telField.getText().isBlank() ? List.of() : List.of(telField.getText().trim()),
                    emailField.getText().isBlank() ? List.of() : List.of(emailField.getText().trim())
            );
            Usuario operador = context.getSesionUsuario().getUsuarioActual();
            CompletableFuture.supplyAsync(() -> context.getGestionarEmpresaUseCase().registrarContacto(operador, c))
                    .whenComplete((guardado, err) -> Platform.runLater(() -> {
                        if (err != null) {
                            Throwable causa = err.getCause() != null ? err.getCause() : err;
                            notificar("Error: " + causa.getMessage(), false);
                        } else {
                            nombreContactoField.clear();
                            cargoField.clear();
                            telField.clear();
                            emailField.clear();
                            notificar("Contacto registrado para " + emp.getNombre(), true);
                            recargarTodoAsync();
                        }
                    }));
        });
        HBox contactoRow = new HBox(8, comboEmpresaContacto, nombreContactoField, cargoField, telField, emailField, btnGuardarContacto);
        contactoCard.getChildren().addAll(contTitle, contactoRow);

        formsRow.getChildren().addAll(crearEmpCard, contactoCard);

        // Tabla de Empresas
        VBox tableCard = new VBox(10);
        tableCard.getStyleClass().add("sica-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        TableView<Empresa> tablaEmpresas = new TableView<>(listaEmpresas);
        tablaEmpresas.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        VBox.setVgrow(tablaEmpresas, Priority.ALWAYS);

        TableColumn<Empresa, Number> colId = new TableColumn<>("ID");
        colId.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getId()));
        colId.setMaxWidth(80);

        TableColumn<Empresa, String> colNombre = new TableColumn<>("Nombre empresa");
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombre()));

        TableColumn<Empresa, String> colContactos = new TableColumn<>("Contactos registrados (4FN)");
        colContactos.setCellValueFactory(c -> {
            List<ContactoEmpresa> contactos = c.getValue().getContactos();
            if (contactos == null || contactos.isEmpty()) {
                return new SimpleStringProperty("Sin contactos");
            }
            String resumen = contactos.stream()
                    .map(ct -> ct.getNombreContacto() + " (" + ct.getCargo() + ") " + ct.getTelefonos() + " " + ct.getCorreos())
                    .reduce((a, b) -> a + " | " + b)
                    .orElse("");
            return new SimpleStringProperty(resumen);
        });

        tablaEmpresas.getColumns().addAll(colId, colNombre, colContactos);
        tableCard.getChildren().add(tablaEmpresas);

        if (puedeGestionarEmpresas()) {
            root.getChildren().add(formsRow);
        }
        root.getChildren().add(tableCard);
        return root;
    }

    private boolean puedeCrearOEditarPersonas() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tienePermiso(u, "crear_persona")
                || auth.tienePermiso(u, "editar_persona")
                || auth.tienePermiso(u, "gestionar_biometria");
    }

    private boolean puedeBloquearPersonas() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tienePermiso(u, "bloquear_persona");
    }

    private boolean puedeGestionarEmpresas() {
        Usuario u = context.getSesionUsuario().getUsuarioActual();
        AutorizacionService auth = context.getAutorizacionService();
        return auth.tieneRol(u, "Superusuario")
                || auth.tieneRol(u, "Administrador del Complejo")
                || auth.tienePermiso(u, "crear_empresa")
                || auth.tienePermiso(u, "editar_empresa");
    }

    private void alternarEstadoAccesoAsync(PerfilCompleto perfil) {
        boolean esActivo = "Activo".equalsIgnoreCase(perfil.estadoAcceso());
        int nuevoEstadoId = esActivo
                ? GestionarPersonaUseCase.ESTADO_ACCESO_PROHIBICION_DEFINITIVA_ID
                : GestionarPersonaUseCase.ESTADO_ACCESO_ACTIVO_ID;

        Usuario operador = context.getSesionUsuario().getUsuarioActual();
        CompletableFuture.runAsync(() -> context.getGestionarPersonaUseCase().cambiarEstadoAcceso(operador, perfil.personaId(), nuevoEstadoId))
                .whenComplete((v, err) -> Platform.runLater(() -> {
                    if (err != null) {
                        Throwable causa = err.getCause() != null ? err.getCause() : err;
                        notificar("Error: " + causa.getMessage(), false);
                    } else {
                        notificar("Estado actualizado para " + perfil.nombrePersona(), true);
                        recargarTodoAsync();
                    }
                }));
    }

    public void recargarTodoAsync() {
        CompletableFuture.supplyAsync(() -> {
            List<PerfilCompleto> perfiles = context.getGestionarPersonaUseCase().listarPerfilesCompletos();
            List<Empresa> empresas = context.getGestionarEmpresaUseCase().listarEmpresas();
            return new Object[]{perfiles, empresas};
        }).thenAccept(res -> Platform.runLater(() -> {
            @SuppressWarnings("unchecked")
            List<PerfilCompleto> perfiles = (List<PerfilCompleto>) res[0];
            @SuppressWarnings("unchecked")
            List<Empresa> empresas = (List<Empresa>) res[1];

            listaPerfiles.setAll(perfiles);
            listaEmpresas.setAll(empresas);
            if (!empresas.isEmpty()) {
                if (comboEmpresaPersona.getValue() == null) comboEmpresaPersona.setValue(empresas.get(0));
                if (comboEmpresaContacto.getValue() == null) comboEmpresaContacto.setValue(empresas.get(0));
            }
        }));
    }

    private void notificar(String mensaje, boolean exito) {
        if (onToast != null) {
            onToast.accept(mensaje, exito);
        }
    }
}
