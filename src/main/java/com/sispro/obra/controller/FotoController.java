package com.sispro.obra.controller;

import com.sispro.obra.dao.IncidenciaDAO;
import com.sispro.obra.model.Incidencia;
import com.sispro.obra.service.AccesoService;
import com.sispro.obra.service.FotoService;
import java.nio.file.Path;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** Sirve la foto de una incidencia solo a quien tiene acceso a su obra (la carpeta de fotos no es pública). */
@Controller
public class FotoController {
    private final IncidenciaDAO incidencias;
    private final AccesoService acceso;
    private final FotoService fotos;

    public FotoController(IncidenciaDAO incidencias, AccesoService acceso, FotoService fotos) {
        this.incidencias = incidencias;
        this.acceso = acceso;
        this.fotos = fotos;
    }

    @GetMapping("/incidencias/{id}/foto")
    ResponseEntity<Resource> foto(@PathVariable Long id, Authentication a) {
        Incidencia i = incidencias.findById(id).orElseThrow();
        acceso.exigirVer(acceso.actual(a), i.obra);
        Path ruta = fotos.ruta(i.fotoNombre);
        if (ruta == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(FotoService.tipoContenido(i.fotoNombre)))
                .header("Content-Disposition", "inline")
                .cacheControl(CacheControl.noStore())
                .body(new FileSystemResource(ruta));
    }
}
