package com.zonaacme.sica.config;

import com.zonaacme.sica.application.port.out.AlertaSonoraPort;
import com.zonaacme.sica.application.port.out.BiometriaFacialPort;
import com.zonaacme.sica.application.port.out.CamaraPort;
import com.zonaacme.sica.application.port.out.GeneradorReportePdfPort;
import com.zonaacme.sica.application.port.out.NotificacionEmailPort;
import com.zonaacme.sica.application.port.out.QrServicePort;
import com.zonaacme.sica.application.sync.SincronizadorEstadoService;
import com.zonaacme.sica.application.usecase.autorizacion.AutenticarUsuarioUseCase;
import com.zonaacme.sica.application.usecase.autorizacion.AutorizacionService;
import com.zonaacme.sica.application.usecase.autorizacion.SesionUsuario;
import com.zonaacme.sica.application.usecase.empresa.GestionarEmpresaUseCase;
import com.zonaacme.sica.application.usecase.incidente.GestionarIncidenteUseCase;
import com.zonaacme.sica.application.usecase.persona.GestionarPersonaUseCase;
import com.zonaacme.sica.application.usecase.reporte.ExportarReporteEvacuacionUseCase;
import com.zonaacme.sica.application.usecase.reporte.GenerarEstadisticasAforoUseCase;
import com.zonaacme.sica.application.usecase.token.GenerarTokenAccesoUseCase;
import com.zonaacme.sica.application.usecase.token.ValidarTokenUseCase;
import com.zonaacme.sica.application.usecase.visita.ConsultarAforoActualUseCase;
import com.zonaacme.sica.application.usecase.visita.ConsultarVisitasPendientesUseCase;
import com.zonaacme.sica.application.usecase.visita.GestionarAprobacionVisitaUseCase;
import com.zonaacme.sica.application.usecase.visita.RegistrarIngresoUseCase;
import com.zonaacme.sica.application.usecase.visita.RegistrarSalidaUseCase;
import com.zonaacme.sica.application.usecase.visita.strategy.EstrategiaValidacionAcceso;
import com.zonaacme.sica.application.usecase.visita.strategy.ValidacionBiometricaStrategy;
import com.zonaacme.sica.application.usecase.visita.strategy.ValidacionPorDocumentoStrategy;
import com.zonaacme.sica.application.usecase.visita.strategy.ValidacionPorTokenStrategy;
import com.zonaacme.sica.application.usecase.visita.strategy.ValidadorAccesoContext;
import com.zonaacme.sica.domain.repository.BitacoraRepository;
import com.zonaacme.sica.domain.repository.EmpresaRepository;
import com.zonaacme.sica.domain.repository.IncidenteRepository;
import com.zonaacme.sica.domain.repository.PersonaRepository;
import com.zonaacme.sica.domain.repository.TokenAccesoRepository;
import com.zonaacme.sica.domain.repository.UsuarioRepository;
import com.zonaacme.sica.domain.repository.VisitaRepository;
import com.zonaacme.sica.infrastructure.database.DatabaseConnectionPool;
import com.zonaacme.sica.infrastructure.hardware.EscaneoQrContinuoService;
import com.zonaacme.sica.infrastructure.hardware.JavaSoundAlertaAdapter;
import com.zonaacme.sica.infrastructure.hardware.OpenCvBiometriaFacialAdapter;
import com.zonaacme.sica.infrastructure.hardware.OpenCvCamaraAdapter;
import com.zonaacme.sica.infrastructure.hardware.ZxingQrService;
import com.zonaacme.sica.infrastructure.persistence.JdbcBitacoraRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcEmpresaRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcIncidenteRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcPersonaRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcTokenAccesoRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcUsuarioRepository;
import com.zonaacme.sica.infrastructure.persistence.JdbcVisitaRepository;
import com.zonaacme.sica.infrastructure.service.GmailNotificacionAdapter;
import com.zonaacme.sica.infrastructure.service.OpenPdfEvacuacionAdapter;

/**
 * Composition Root de SICA: instancia e inyecta explícitamente todos los puertos y adaptadores
 * de la Arquitectura Hexagonal sin frameworks externos pesados.
 */
public final class SicaApplicationContext {

    private final DatabaseConnectionPool connectionPool;

    // Repositorios (Puertos de salida de persistencia)
    private final UsuarioRepository usuarioRepository;
    private final EmpresaRepository empresaRepository;
    private final PersonaRepository personaRepository;
    private final VisitaRepository visitaRepository;
    private final TokenAccesoRepository tokenAccesoRepository;
    private final IncidenteRepository incidenteRepository;
    private final BitacoraRepository bitacoraRepository;

    // Hardware y Servicios Externos (Puertos de salida)
    private final QrServicePort qrServicePort;
    private final CamaraPort camaraPort;
    private final BiometriaFacialPort biometriaFacialPort;
    private final EscaneoQrContinuoService escaneoQrContinuoService;
    private final AlertaSonoraPort alertaSonoraPort;
    private final NotificacionEmailPort notificacionEmailPort;
    private final GeneradorReportePdfPort generadorReportePdfPort;

    // Seguridad, Estrategias y Sincronización
    private final AutorizacionService autorizacionService;
    private final SesionUsuario sesionUsuario;
    private final ValidadorAccesoContext validadorAccesoContext;
    private final SincronizadorEstadoService sincronizadorEstadoService;

    // Casos de Uso
    private final AutenticarUsuarioUseCase autenticarUsuarioUseCase;
    private final RegistrarIngresoUseCase registrarIngresoUseCase;
    private final RegistrarSalidaUseCase registrarSalidaUseCase;
    private final GestionarAprobacionVisitaUseCase gestionarAprobacionVisitaUseCase;
    private final ConsultarAforoActualUseCase consultarAforoActualUseCase;
    private final ConsultarVisitasPendientesUseCase consultarVisitasPendientesUseCase;
    private final GestionarPersonaUseCase gestionarPersonaUseCase;
    private final GestionarEmpresaUseCase gestionarEmpresaUseCase;
    private final GenerarTokenAccesoUseCase generarTokenAccesoUseCase;
    private final ValidarTokenUseCase validarTokenUseCase;
    private final GestionarIncidenteUseCase gestionarIncidenteUseCase;
    private final GenerarEstadisticasAforoUseCase generarEstadisticasAforoUseCase;
    private final ExportarReporteEvacuacionUseCase exportarReporteEvacuacionUseCase;

    public SicaApplicationContext() {
        this.connectionPool = DatabaseConnectionPool.getInstance();

        // 1. Adaptadores JDBC 4FN
        this.usuarioRepository = new JdbcUsuarioRepository(connectionPool);
        this.empresaRepository = new JdbcEmpresaRepository(connectionPool);
        this.personaRepository = new JdbcPersonaRepository(connectionPool);
        this.visitaRepository = new JdbcVisitaRepository(connectionPool);
        this.tokenAccesoRepository = new JdbcTokenAccesoRepository(connectionPool);
        this.incidenteRepository = new JdbcIncidenteRepository(connectionPool);
        this.bitacoraRepository = new JdbcBitacoraRepository(connectionPool);

        // 2. Adaptadores de Hardware y Servicios
        this.qrServicePort = new ZxingQrService();
        this.camaraPort = new OpenCvCamaraAdapter();
        this.biometriaFacialPort = new OpenCvBiometriaFacialAdapter();
        this.escaneoQrContinuoService = new EscaneoQrContinuoService(
                camaraPort, qrServicePort, biometriaFacialPort, EscaneoQrContinuoService.DEFAULT_COOLDOWN_MS
        );
        this.alertaSonoraPort = new JavaSoundAlertaAdapter();
        this.notificacionEmailPort = new GmailNotificacionAdapter();
        this.generadorReportePdfPort = new OpenPdfEvacuacionAdapter();

        // 3. Seguridad y Patrón Strategy
        this.autorizacionService = new AutorizacionService();
        this.sesionUsuario = SesionUsuario.getInstance();

        EstrategiaValidacionAcceso porDocumento = new ValidacionPorDocumentoStrategy(personaRepository);
        EstrategiaValidacionAcceso porToken = new ValidacionPorTokenStrategy(tokenAccesoRepository, visitaRepository, personaRepository);
        EstrategiaValidacionAcceso biometrica = new ValidacionBiometricaStrategy(personaRepository);
        this.validadorAccesoContext = new ValidadorAccesoContext(porDocumento, porToken, biometrica);

        // 4. Patrón Observer + Polling Multi-PC
        this.sincronizadorEstadoService = new SincronizadorEstadoService(visitaRepository);

        // 5. Casos de Uso
        this.autenticarUsuarioUseCase = new AutenticarUsuarioUseCase(usuarioRepository, bitacoraRepository);
        this.registrarIngresoUseCase = new RegistrarIngresoUseCase(
                autorizacionService, validadorAccesoContext, visitaRepository, tokenAccesoRepository, bitacoraRepository
        );
        this.registrarSalidaUseCase = new RegistrarSalidaUseCase(
                autorizacionService, visitaRepository, bitacoraRepository
        );
        this.gestionarAprobacionVisitaUseCase = new GestionarAprobacionVisitaUseCase(
                autorizacionService, visitaRepository, bitacoraRepository
        );
        this.consultarAforoActualUseCase = new ConsultarAforoActualUseCase(visitaRepository);
        this.consultarVisitasPendientesUseCase = new ConsultarVisitasPendientesUseCase(visitaRepository);
        this.gestionarPersonaUseCase = new GestionarPersonaUseCase(
                autorizacionService, personaRepository, bitacoraRepository
        );
        this.gestionarEmpresaUseCase = new GestionarEmpresaUseCase(
                autorizacionService, empresaRepository, bitacoraRepository
        );
        this.generarTokenAccesoUseCase = new GenerarTokenAccesoUseCase(tokenAccesoRepository);
        this.validarTokenUseCase = new ValidarTokenUseCase(tokenAccesoRepository);
        this.gestionarIncidenteUseCase = new GestionarIncidenteUseCase(
                autorizacionService, incidenteRepository, bitacoraRepository
        );
        this.generarEstadisticasAforoUseCase = new GenerarEstadisticasAforoUseCase(
                visitaRepository, personaRepository
        );
        this.exportarReporteEvacuacionUseCase = new ExportarReporteEvacuacionUseCase(
                autorizacionService, visitaRepository, generarEstadisticasAforoUseCase, generadorReportePdfPort, bitacoraRepository
        );
    }

    public DatabaseConnectionPool getConnectionPool() {
        return connectionPool;
    }

    public UsuarioRepository getUsuarioRepository() {
        return usuarioRepository;
    }

    public EmpresaRepository getEmpresaRepository() {
        return empresaRepository;
    }

    public PersonaRepository getPersonaRepository() {
        return personaRepository;
    }

    public VisitaRepository getVisitaRepository() {
        return visitaRepository;
    }

    public TokenAccesoRepository getTokenAccesoRepository() {
        return tokenAccesoRepository;
    }

    public IncidenteRepository getIncidenteRepository() {
        return incidenteRepository;
    }

    public BitacoraRepository getBitacoraRepository() {
        return bitacoraRepository;
    }

    public QrServicePort getQrServicePort() {
        return qrServicePort;
    }

    public CamaraPort getCamaraPort() {
        return camaraPort;
    }

    public BiometriaFacialPort getBiometriaFacialPort() {
        return biometriaFacialPort;
    }

    public EscaneoQrContinuoService getEscaneoQrContinuoService() {
        return escaneoQrContinuoService;
    }

    public AlertaSonoraPort getAlertaSonoraPort() {
        return alertaSonoraPort;
    }

    public NotificacionEmailPort getNotificacionEmailPort() {
        return notificacionEmailPort;
    }

    public GeneradorReportePdfPort getGeneradorReportePdfPort() {
        return generadorReportePdfPort;
    }

    public AutorizacionService getAutorizacionService() {
        return autorizacionService;
    }

    public SesionUsuario getSesionUsuario() {
        return sesionUsuario;
    }

    public ValidadorAccesoContext getValidadorAccesoContext() {
        return validadorAccesoContext;
    }

    public SincronizadorEstadoService getSincronizadorEstadoService() {
        return sincronizadorEstadoService;
    }

    public AutenticarUsuarioUseCase getAutenticarUsuarioUseCase() {
        return autenticarUsuarioUseCase;
    }

    public RegistrarIngresoUseCase getRegistrarIngresoUseCase() {
        return registrarIngresoUseCase;
    }

    public RegistrarSalidaUseCase getRegistrarSalidaUseCase() {
        return registrarSalidaUseCase;
    }

    public GestionarAprobacionVisitaUseCase getGestionarAprobacionVisitaUseCase() {
        return gestionarAprobacionVisitaUseCase;
    }

    public ConsultarAforoActualUseCase getConsultarAforoActualUseCase() {
        return consultarAforoActualUseCase;
    }

    public ConsultarVisitasPendientesUseCase getConsultarVisitasPendientesUseCase() {
        return consultarVisitasPendientesUseCase;
    }

    public GestionarPersonaUseCase getGestionarPersonaUseCase() {
        return gestionarPersonaUseCase;
    }

    public GestionarEmpresaUseCase getGestionarEmpresaUseCase() {
        return gestionarEmpresaUseCase;
    }

    public GenerarTokenAccesoUseCase getGenerarTokenAccesoUseCase() {
        return generarTokenAccesoUseCase;
    }

    public ValidarTokenUseCase getValidarTokenUseCase() {
        return validarTokenUseCase;
    }

    public GestionarIncidenteUseCase getGestionarIncidenteUseCase() {
        return gestionarIncidenteUseCase;
    }

    public GenerarEstadisticasAforoUseCase getGenerarEstadisticasAforoUseCase() {
        return generarEstadisticasAforoUseCase;
    }

    public ExportarReporteEvacuacionUseCase getExportarReporteEvacuacionUseCase() {
        return exportarReporteEvacuacionUseCase;
    }

    public void shutdown() {
        try {
            escaneoQrContinuoService.detener();
        } catch (Exception ignored) {
        }
        try {
            sincronizadorEstadoService.detener();
        } catch (Exception ignored) {
        }
        try {
            sesionUsuario.cerrarSesion();
        } catch (Exception ignored) {
        }
        try {
            connectionPool.close();
        } catch (Exception ignored) {
        }
    }
}
