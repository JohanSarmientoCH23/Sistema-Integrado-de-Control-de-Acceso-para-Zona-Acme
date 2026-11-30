package com.zonaacme.sica;

import com.zonaacme.sica.infrastructure.ui.SicaJavaFxApp;

/**
 * Lanzador indirecto (Fat-JAR / Classpath Launcher) para iniciar SICA en JavaFX
 * sin requerir module-info.java, compatible con clic en Run desde VS Code/IDE o .\mvnw.cmd javafx:run.
 */
public class Main {
    public static void main(String[] args) {
        SicaJavaFxApp.launchApp(args);
    }
}
