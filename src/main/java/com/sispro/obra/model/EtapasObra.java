package com.sispro.obra.model;
import java.util.List;

/** Etapas estándar de una obra (se usan en el registro de incidencias y en las etapas de cada obra). */
public final class EtapasObra {
    private EtapasObra() { }
    public static final List<String> NOMBRES = List.of(
            "Planificación y diseño",
            "Permisos y licencias",
            "Preparación del terreno y cimentación",
            "Estructura y cerramientos",
            "Instalaciones y acabados",
            "Inspección, entrega y postconstrucción");
}
