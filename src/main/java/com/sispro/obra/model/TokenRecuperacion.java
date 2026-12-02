package com.sispro.obra.model;
import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Enlace de recuperación de contraseña: solo se guarda el hash del token, vence y se usa una sola vez. */
@Entity @Table(name="tokens_recuperacion")
public class TokenRecuperacion {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(optional=false) public Usuario usuario;
 @Column(nullable=false,unique=true,length=64) public String tokenHash;
 @Column(nullable=false) public LocalDateTime expira;
 @Column(nullable=false) public boolean usado=false;
 @Column(nullable=false) public LocalDateTime creado=LocalDateTime.now();
}
