package com.sispro.obra.service;

import com.sispro.obra.dao.TokenRecuperacionDAO;
import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.model.TokenRecuperacion;
import com.sispro.obra.model.Usuario;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recuperación de contraseña por enlace: el token es aleatorio (256 bits), se guarda solo su hash SHA-256,
 * vence (15 min el pedido por el usuario, 60 min el generado por el administrador) y se usa una sola vez.
 * El pedido público nunca revela si el correo existe.
 */
@Service
public class RecuperacionService {
    private static final Logger LOG = LoggerFactory.getLogger(RecuperacionService.class);
    public static final int MINUTOS_VALIDEZ = 15;
    public static final int MINUTOS_VALIDEZ_ADMIN = 60;
    private static final int SEGUNDOS_ENTRE_PEDIDOS = 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UsuarioDAO usuarios;
    private final TokenRecuperacionDAO tokens;
    private final UsuarioService usuarioService;
    private final AuditoriaService auditoria;
    private final ObjectProvider<JavaMailSender> correo;
    private final String baseUrl;
    private final String remitente;

    public RecuperacionService(UsuarioDAO usuarios, TokenRecuperacionDAO tokens, UsuarioService usuarioService,
                               AuditoriaService auditoria, ObjectProvider<JavaMailSender> correo,
                               @Value("${sispro.base-url:http://localhost:8080}") String baseUrl,
                               @Value("${sispro.mail.from:no-reply@sispro.local}") String remitente) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.usuarioService = usuarioService;
        this.auditoria = auditoria;
        this.correo = correo;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.remitente = remitente;
    }

    /** Pedido público: si el correo existe y la cuenta está activa se envía el enlace; en todo caso no se revela nada. */
    @Transactional
    public void solicitar(String correoUsuario) {
        if (correoUsuario == null || correoUsuario.isBlank()) return;
        Optional<Usuario> encontrado = usuarios.findByCorreoIgnoreCase(correoUsuario.trim());
        if (encontrado.isEmpty() || !encontrado.get().activo) return;
        Usuario u = encontrado.get();
        LocalDateTime limite = LocalDateTime.now().minusSeconds(SEGUNDOS_ENTRE_PEDIDOS);
        boolean muyReciente = tokens.findByUsuarioIdAndUsadoFalse(u.id).stream().anyMatch(t -> t.creado.isAfter(limite));
        if (muyReciente) return;   // evita llenar la bandeja de correos
        String enlace = crearEnlace(u, MINUTOS_VALIDEZ);
        auditoria.registrar(u.correo, "RECUPERACION_SOLICITADA", "");
        enviar(u, enlace);
    }

    /** El administrador genera un enlace para entregarlo al usuario (sirve cuando no hay correo configurado). */
    @Transactional
    public String enlaceParaAdministrador(Long usuarioId, String adminCorreo) {
        Usuario u = usuarios.findById(usuarioId).orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado."));
        if (!u.activo) throw new IllegalArgumentException("El usuario está desactivado.");
        String enlace = crearEnlace(u, MINUTOS_VALIDEZ_ADMIN);
        auditoria.registrar(adminCorreo, "ENLACE_RECUPERACION", "Usuario " + u.id);
        return enlace;
    }

    public boolean tokenValido(String token) {
        return buscarVigente(token).isPresent();
    }

    @Transactional
    public void restablecer(String token, String clave, String confirmar) {
        TokenRecuperacion t = buscarVigente(token).orElseThrow(() ->
                new IllegalArgumentException("El enlace no es válido o ya venció. Solicita uno nuevo."));
        if (clave == null || !clave.equals(confirmar)) throw new IllegalArgumentException("Las contraseñas no coinciden.");
        usuarioService.cambiarClave(t.usuario, clave);   // valida la política antes de consumir el enlace
        t.usado = true;
        tokens.save(t);
        invalidarPendientes(t.usuario);
        auditoria.registrar(t.usuario.correo, "CLAVE_RESTABLECIDA", "");
    }

    private Optional<TokenRecuperacion> buscarVigente(String token) {
        if (token == null || token.length() < 20 || token.length() > 100) return Optional.empty();
        LocalDateTime ahora = LocalDateTime.now();
        return tokens.findByTokenHash(sha256(token))
                .filter(t -> !t.usado && t.expira.isAfter(ahora) && t.usuario.activo);
    }

    private String crearEnlace(Usuario u, int minutos) {
        invalidarPendientes(u);   // un solo enlace vigente por usuario
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        TokenRecuperacion t = new TokenRecuperacion();
        t.usuario = u;
        t.tokenHash = sha256(token);
        t.expira = LocalDateTime.now().plusMinutes(minutos);
        tokens.save(t);
        return baseUrl + "/restablecer?token=" + token;
    }

    private void invalidarPendientes(Usuario u) {
        for (TokenRecuperacion t : tokens.findByUsuarioIdAndUsadoFalse(u.id)) {
            if (t.usado) continue;
            t.usado = true;
            tokens.save(t);
        }
    }

    private void enviar(Usuario u, String enlace) {
        JavaMailSender sender = correo.getIfAvailable();
        if (sender == null) {
            // Sin correo configurado (modo desarrollo/clase): el enlace se muestra solo en la consola del servidor.
            LOG.warn("Correo no configurado. Enlace de recuperación para {} (vale {} min, un solo uso): {}",
                    u.correo, MINUTOS_VALIDEZ, enlace);
            return;
        }
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(remitente);
            m.setTo(u.correo);
            m.setSubject("SISPRO-OBRA: recuperar contraseña");
            m.setText("Hola " + u.nombre + ",\n\nPara crear una nueva contraseña abre este enlace. "
                    + "Vale " + MINUTOS_VALIDEZ + " minutos y solo se puede usar una vez:\n" + enlace
                    + "\n\nSi no lo pediste tú, ignora este mensaje: tu contraseña no cambiará.");
            sender.send(m);
        } catch (MailException e) {
            LOG.error("No se pudo enviar el correo de recuperación a {}", u.correo, e);
        }
    }

    static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
