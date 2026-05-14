package com.example.restaurant.repository.user;

import com.example.restaurant.domain.user.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByToken(String token);
    void deleteByUserId(Long userId);
    Optional<RefreshToken> findByTokenAndRevokedFalse(String token);
    List<RefreshToken> findAllByUserIdAndRevokedFalse(Long userId);
}
