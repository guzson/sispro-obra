package com.sispro.obra.service;

import com.sispro.obra.dao.TokenRecuperacionDAO;
import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.model.TokenRecuperacion;
import com.sispro.obra.model.Usuario;
import jakarta.mail.internet.MimeMessage;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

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
    private final BrevoClient brevo;
    private final String baseUrl;
    private final String remitente;
    private final boolean correoConfigurado;

    public RecuperacionService(UsuarioDAO usuarios, TokenRecuperacionDAO tokens, UsuarioService usuarioService,
                               AuditoriaService auditoria, ObjectProvider<JavaMailSender> correo, BrevoClient brevo,
                               @Value("${sispro.base-url:auto}") String baseUrl,
                               @Value("${server.port:8080}") String puerto,
                               @Value("${sispro.mail.from:}") String remitente,
                               @Value("${spring.mail.username:}") String usuarioCorreo,
                               @Value("${spring.mail.password:}") String claveCorreo) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.usuarioService = usuarioService;
        this.auditoria = auditoria;
        this.correo = correo;
        this.brevo = brevo;
        this.baseUrl = resolverBaseUrl(baseUrl, puerto);
        this.correoConfigurado = usuarioCorreo != null && !usuarioCorreo.isBlank() && claveCorreo != null && !claveCorreo.isBlank();
        this.remitente = (remitente == null || remitente.isBlank()) ? usuarioCorreo : remitente;
    }

    @PostConstruct
    void avisarEstadoDelCorreo() {
        LOG.info("Los enlaces de recuperación usarán la dirección: {}  (cámbiala con sispro.base-url si no es la correcta)", baseUrl);
        if (brevo.activo()) LOG.info("Recuperación de contraseña: ENVÍO POR API DE BREVO ACTIVO (remitente: {}).", brevo.remitente());
        else if (correoConfigurado) LOG.info("Recuperación de contraseña: ENVÍO DE CORREO ACTIVO (remitente: {}).", remitente);
        else LOG.warn("Recuperación de contraseña: correo NO configurado (completa spring.mail.username y spring.mail.password en application.properties). "
                + "Mientras tanto, el enlace se mostrará en esta consola."); 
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
        if (brevo.activo()) {
            // Producción (Render): API web de Brevo por HTTPS. El logo se carga desde la dirección pública de la app.
            String destinoApi = u.correo;
            String nombreApi = u.nombre;
            String html = htmlCorreo(nombreApi, enlace, baseUrl + "/img/logo-correo.png");
            CompletableFuture.runAsync(() -> {
                try {
                    brevo.enviar(destinoApi, nombreApi, "SISPRO-OBRA: recuperar contraseña", html, textoPlano(nombreApi, enlace));
                    LOG.info("Correo de recuperación enviado (Brevo) a {}", destinoApi);
                } catch (Exception e) {
                    LOG.error("No se pudo enviar el correo de recuperación (Brevo) a {}: {}", destinoApi, e.getMessage());
                }
            });
            return;
        }
        JavaMailSender sender = correoConfigurado ? correo.getIfAvailable() : null;
        if (sender == null) {
            // Sin correo configurado (modo desarrollo/clase): el enlace se muestra solo en la consola del servidor.
            LOG.warn("Correo no configurado. Enlace de recuperación para {} (vale {} min, un solo uso): {}",
                    u.correo, MINUTOS_VALIDEZ, enlace);
            return;
        }
        String destino = u.correo;
        String nombre = u.nombre;
        // Se envía en segundo plano: la pantalla responde igual de rápido exista o no el correo.
        CompletableFuture.runAsync(() -> {
            try {
                MimeMessage mime = sender.createMimeMessage();
                MimeMessageHelper h = new MimeMessageHelper(mime, true, "UTF-8");
                h.setFrom(remitente, "SISPRO-OBRA");
                h.setTo(destino);
                h.setSubject("SISPRO-OBRA: recuperar contraseña");
                h.setText(textoPlano(nombre, enlace), htmlCorreo(nombre, enlace));
                h.addInline("logo", new ClassPathResource("static/img/logo-correo.png"), "image/png");
                sender.send(mime);
                LOG.info("Correo de recuperación enviado a {}", destino);
            } catch (Exception e) {
                String causa = e instanceof MailException me ? me.getMostSpecificCause().getMessage() : e.getMessage();
                LOG.error("No se pudo enviar el correo de recuperación a {}: {}", destino, causa);
            }
        });
    }

    private static String textoPlano(String nombre, String enlace) {
        return "Hola " + nombre + ",\n\nRecibimos una solicitud para crear una nueva contraseña en SISPRO-OBRA.\n\n"
                + "Abre este enlace (vale " + MINUTOS_VALIDEZ + " minutos y solo se puede usar una vez):\n" + enlace
                + "\n\nSi no lo pediste tú, ignora este mensaje: tu contraseña no cambiará.\n\nSISPRO-OBRA";
    }

    /** Correo con el logo de SISPRO-OBRA incrustado (cid:logo) y un botón para crear la nueva contraseña. */
    static String htmlCorreo(String nombre, String enlace) {
        return htmlCorreo(nombre, enlace, "cid:logo");
    }

    static String htmlCorreo(String nombre, String enlace, String logoSrc) {
        String n = HtmlUtils.htmlEscape(nombre == null ? "" : nombre);
        String l = HtmlUtils.htmlEscape(enlace);
        return "<div style=\"background:#eef3fa;padding:24px 12px;font-family:Arial,Helvetica,sans-serif\">"
            + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:520px;margin:0 auto;background:#ffffff;border-radius:14px;overflow:hidden\">"
            + "<tr><td align=\"center\" style=\"background:#0d2a4f;padding:24px 16px\">"
            + "<img src=\"" + HtmlUtils.htmlEscape(logoSrc) + "\" width=\"64\" height=\"64\" alt=\"SISPRO-OBRA\" style=\"display:block;border-radius:14px;margin:0 auto 10px\">"
            + "<div style=\"color:#ffffff;font-size:21px;font-weight:bold\">SISPRO-OBRA</div>"
            + "<div style=\"color:#9db4ce;font-size:11px;letter-spacing:1px;margin-top:3px\">CONTROL DE CONSTRUCCIÓN</div></td></tr>"
            + "<tr><td style=\"padding:28px 28px 8px;color:#1b2a41;font-size:15px;line-height:1.55\">"
            + "<p style=\"margin:0 0 12px\">Hola <b>" + n + "</b>,</p>"
            + "<p style=\"margin:0\">Recibimos una solicitud para crear una nueva contraseña en tu cuenta de SISPRO-OBRA.</p></td></tr>"
            + "<tr><td align=\"center\" style=\"padding:18px 28px 20px\">"
            + "<a href=\"" + l + "\" style=\"background:#2b73dc;color:#ffffff;text-decoration:none;font-weight:bold;padding:13px 26px;border-radius:10px;display:inline-block\">Crear nueva contraseña</a></td></tr>"
            + "<tr><td style=\"padding:0 28px 26px;color:#5b6b82;font-size:12.5px;line-height:1.55\">"
            + "El enlace vale " + MINUTOS_VALIDEZ + " minutos y solo se puede usar una vez.<br>"
            + "Si el botón no funciona, copia y pega esta dirección en tu navegador:<br>"
            + "<span style=\"word-break:break-all;color:#2b73dc\">" + l + "</span><br><br>"
            + "Si no lo pediste tú, ignora este mensaje: tu contraseña no cambiará.</td></tr></table></div>";
    }

    private static final List<String> ADAPTADORES_VIRTUALES = List.of(
            "virtual", "vmware", "vbox", "hyper-v", "vethernet", "docker", "wsl", "tap-", "tunnel", "loopback", "bluetooth");

    /** Si no se configura sispro.base-url (o vale "auto"), usa la IP de esta computadora en la red local, para que el enlace abra desde el celular. */
    static String resolverBaseUrl(String configurada, String puerto) {
        if (configurada != null && !configurada.isBlank() && !configurada.trim().equalsIgnoreCase("auto")) {
            String c = configurada.trim();
            return c.endsWith("/") ? c.substring(0, c.length() - 1) : c;
        }
        String ip = ipLocal();
        return "http://" + (ip != null ? ip : "localhost") + ":" + puerto;
    }

    private static String ipLocal() {
        try {
            var interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                String nombre = (ni.getDisplayName() + " " + ni.getName()).toLowerCase();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual() || ni.isPointToPoint()
                        || ADAPTADORES_VIRTUALES.stream().anyMatch(nombre::contains)) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (SocketException ignorada) { }
        return null;
    }

    static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
