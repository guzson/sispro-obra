package com.sispro.obra.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Fotos opcionales de incidencias: valida el tipo real por cabecera, limita el tamaño y usa nombres aleatorios. */
@Service
public class FotoService {
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final Pattern NOMBRE_VALIDO = Pattern.compile("^[0-9a-f]{32}\\.(jpg|png|webp)$");
    private final Path carpeta;

    public FotoService(@Value("${sispro.uploads.dir:uploads}") String dir) {
        this.carpeta = Paths.get(dir, "incidencias").toAbsolutePath().normalize();
    }

    /** Guarda la foto (opcional). Devuelve el nombre guardado, o null si no se envió archivo. */
    public String guardar(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) return null;
        if (archivo.getSize() > MAX_BYTES) throw new IllegalArgumentException("La foto no puede pesar más de 5 MB.");
        try {
            byte[] cabecera;
            try (InputStream in = archivo.getInputStream()) { cabecera = in.readNBytes(12); }
            String ext = extension(cabecera);
            if (ext == null) throw new IllegalArgumentException("Solo se permiten fotos JPG, PNG o WEBP.");
            Files.createDirectories(carpeta);
            String nombre = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            try (InputStream in = archivo.getInputStream()) { Files.copy(in, carpeta.resolve(nombre)); }
            return nombre;
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar la foto.", e);
        }
    }

    /** Detecta el formato real del archivo por sus primeros bytes (no por la extensión). */
    static String extension(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return "png";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    /** Ruta segura del archivo, o null si el nombre no es válido o no existe. */
    public Path ruta(String nombre) {
        if (nombre == null || !NOMBRE_VALIDO.matcher(nombre).matches()) return null;
        Path p = carpeta.resolve(nombre).normalize();
        return p.startsWith(carpeta) && Files.isRegularFile(p) ? p : null;
    }

    public void eliminar(String nombre) {
        Path p = ruta(nombre);
        if (p != null) { try { Files.deleteIfExists(p); } catch (IOException ignorada) { } }
    }

    public static String tipoContenido(String nombre) {
        return nombre.endsWith(".png") ? "image/png" : nombre.endsWith(".webp") ? "image/webp" : "image/jpeg";
    }
}
