package com.sispro.obra.controller;

import com.sispro.obra.dao.UsuarioDAO;
import com.sispro.obra.service.RecuperacionService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class RecuperacionController {
    private static final Logger LOG = LoggerFactory.getLogger(RecuperacionController.class);
    private final RecuperacionService servicio;
    private final UsuarioDAO usuarios;

    public RecuperacionController(RecuperacionService servicio, UsuarioDAO usuarios) {
        this.servicio = servicio;
        this.usuarios = usuarios;
    }

    @GetMapping("/recuperar")
    String formulario() { return "recuperar"; }

    /** Responde siempre lo mismo, exista o no el correo. */
    @PostMapping("/recuperar")
    String solicitar(@RequestParam String correo) {
        try { servicio.solicitar(correo); }
        catch (RuntimeException e) { LOG.error("Error al procesar la recuperación de contraseña", e); }
        return "redirect:/recuperar?enviado";
    }

    @GetMapping("/restablecer")
    String restablecerForm(@RequestParam(required = false) String token, Model m) {
        boolean valido = servicio.tokenValido(token);
        m.addAttribute("valido", valido);
        m.addAttribute("token", valido ? token : "");
        return "restablecer";
    }

    @PostMapping("/restablecer")
    String restablecer(@RequestParam String token, @RequestParam String clave,
                       @RequestParam String confirmar, RedirectAttributes r) {
        if (!servicio.tokenValido(token)) return "redirect:/recuperar?invalido";
        try {
            servicio.restablecer(token, clave, confirmar);
            return "redirect:/login?restablecida";
        } catch (IllegalArgumentException e) {
            r.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("Error al restablecer la contraseña", e);
            r.addFlashAttribute("error", "No se pudo completar la operación. Intenta nuevamente.");
        }
        return "redirect:/restablecer?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    /** Solo administrador (la ruta /usuarios/** ya está restringida): genera un enlace para entregarlo al usuario. */
    @PostMapping("/usuarios/{id}/recuperar")
    String enlaceAdministrador(@PathVariable Long id, Authentication a, RedirectAttributes r) {
        try {
            String enlace = servicio.enlaceParaAdministrador(id, a.getName());
            String nombre = usuarios.findById(id).map(u -> u.nombre).orElse("el usuario");
            r.addFlashAttribute("ok", "Enlace para " + nombre + " (vale " + RecuperacionService.MINUTOS_VALIDEZ_ADMIN
                    + " min y se usa una sola vez): " + enlace);
        } catch (IllegalArgumentException e) {
            r.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("Error al generar el enlace de recuperación", e);
            r.addFlashAttribute("error", "No se pudo completar la operación. Intenta nuevamente.");
        }
        return "redirect:/usuarios";
    }
}
