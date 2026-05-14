package com.example.restaurant.service.auth;

import com.example.restaurant.domain.user.*;
import com.example.restaurant.dto.auth.*;
import com.example.restaurant.exception.BadRequestException;
import com.example.restaurant.repository.user.*;
import com.example.restaurant.security.JwtUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authManager;
    private final JwtUtils jwtUtils;
    private final UserRepository userRepo;
    private final RefreshTokenRepository refreshTokenRepo;
    private final RoleRepository roleRepo;
    private final PasswordEncoder passwordEncoder;

    // ─── Đăng ký ────────────────────────────────────────────────────────────────
    @Transactional
    public void signup(SignupRequest req) {
        if (userRepo.existsByUsername(req.getUsername()))
            throw new BadRequestException("Tên đăng nhập đã tồn tại!");

        if (userRepo.existsByEmail(req.getEmail()))
            throw new BadRequestException("Email đã được sử dụng!");

        Role defaultRole = roleRepo.findByName("ROLE_USER")
                .orElseThrow(() -> new BadRequestException("Không tìm thấy role mặc định!"));

        User user = User.builder()
                .username(req.getUsername())
                .password(passwordEncoder.encode(req.getPassword()))
                .email(req.getEmail())
                .fullName(req.getFullName())
                .status(UserStatus.PENDING)
                .role(defaultRole)
                .build();

        userRepo.save(user);
    }

    // ─── Đăng nhập ──────────────────────────────────────────────────────────────
    @Transactional
    public AuthResponse login(LoginRequest req) {
        try {
            authManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.getUsername(), req.getPassword())
            );
        } catch (BadCredentialsException ex) {
            throw new BadRequestException("Sai tên đăng nhập hoặc mật khẩu!");
        }

        User user = userRepo.findByUsername(req.getUsername())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy tài khoản người dùng!"));

        checkUserStatus(user);

        revokeAllRefreshTokens(user);

        String roleName    = user.getRole().getName();
        System.out.printf("Rolename: %s%n", roleName);
        String accessToken = jwtUtils.generateAccessToken(user.getUsername(), roleName);
        String refreshToken = jwtUtils.generateRefreshToken(user.getUsername());

        saveRefreshToken(user, refreshToken);

        return AuthResponse.builder()
                .username(user.getUsername())
                .roleName(roleName)
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();
    }

    // ─── Làm mới Access Token ───────────────────────────────────────────────────
    @Transactional(readOnly = true)
    public TokenRefreshResponse refresh(String refreshToken) {
        RefreshToken tokenEntity = refreshTokenRepo.findByTokenAndRevokedFalse(refreshToken)
                .orElseThrow(() -> new BadRequestException("Refresh token không hợp lệ hoặc đã bị thu hồi."));

        if (tokenEntity.getExpiryDate().isBefore(Instant.now()))
            throw new BadRequestException("Refresh token đã hết hạn. Vui lòng đăng nhập lại.");

        User user = tokenEntity.getUser();
        String newAccessToken = jwtUtils.generateAccessToken(user.getUsername(), user.getRole().getName());

        return new TokenRefreshResponse(newAccessToken);
    }

    // ─── Đăng xuất ──────────────────────────────────────────────────────────────
    @Transactional
    public void logout(String refreshToken) {
        refreshTokenRepo.findByToken(refreshToken)
                .ifPresent(token -> {
                    token.setRevoked(true);
                    refreshTokenRepo.save(token);
                });
    }

    // ─── Private helpers ────────────────────────────────────────────────────────
    private void checkUserStatus(User user) {
        switch (user.getStatus()) {
            case SUSPENDED -> throw new BadRequestException("Tài khoản đang bị tạm khóa.");
            case DISABLED  -> throw new BadRequestException("Tài khoản đã bị vô hiệu hóa.");
            case PENDING   -> {
                user.setStatus(UserStatus.ACTIVE);
                userRepo.save(user);
            }
            default -> {}
        }
    }

    private void revokeAllRefreshTokens(User user) {
        refreshTokenRepo.findAllByUserIdAndRevokedFalse(user.getId())
                .forEach(token -> {
                    token.setRevoked(true);
                    refreshTokenRepo.save(token);
                });
    }

    private void saveRefreshToken(User user, String refreshToken) {
        RefreshToken tokenEntity = RefreshToken.builder()
                .token(refreshToken)
                .user(user)
                .expiryDate(Instant.now().plusMillis(jwtUtils.getRefreshExpirationMs()))
                .revoked(false)
                .build();
        refreshTokenRepo.save(tokenEntity);
    }
}