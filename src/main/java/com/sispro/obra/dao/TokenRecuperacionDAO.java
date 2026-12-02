package com.sispro.obra.dao;
import com.sispro.obra.model.TokenRecuperacion;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
public interface TokenRecuperacionDAO extends JpaRepository<TokenRecuperacion,Long> {
 Optional<TokenRecuperacion> findByTokenHash(String tokenHash);
 List<TokenRecuperacion> findByUsuarioIdAndUsadoFalse(Long usuarioId);
}
