package com.example.restaurant.dto.auth;

import lombok.Data;

@Data
public class SignupRequest {
    private String username;
    private String password;
    private String email;
    private String fullName;
}