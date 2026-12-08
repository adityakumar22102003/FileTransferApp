package com.learning.FTP.Controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;


@RestController
@RequestMapping("/api/auth")
public class LoginController {

    public record LoginRequest(
        String email,
         String password) {
    }

    public record LoginResponse(
            String message,
            String email) {
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
                    @RequestBody LoginRequest request) {

            // Demo-only authentication logic
            // Replace with database-backed authentication
            // before using with real users.

            boolean validEmail = "admin@example.com".equals(request.email());

            boolean validPassword = "Demo@123".equals(request.password());

            if (validEmail && validPassword) {
                    return ResponseEntity.ok(
                                    new LoginResponse(
                                                    "Login successful",
                                                    request.email()));
            }

            return ResponseEntity
                            .status(HttpStatus.UNAUTHORIZED)
                            .body(new LoginResponse(
                                            "Invalid email or password",
                                            null));
    }
    
    @GetMapping("/abc")
    public String checkhealth() {
        return new String("Health check successful");
    }
    
}