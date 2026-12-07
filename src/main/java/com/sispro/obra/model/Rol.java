package com.sispro.obra.model;

/** Roles del sistema. El nombre del enum se guarda en la base de datos; la etiqueta es lo que ve el usuario en pantalla. */
public enum Rol {
    ADMINISTRADOR("Administrador"),
    SUPERVISOR("Ingeniero - Supervisor"),
    TRABAJADOR("Trabajador");

    private final String etiqueta;

    Rol(String etiqueta) { this.etiqueta = etiqueta; }

    public String getEtiqueta() { return etiqueta; }
}
