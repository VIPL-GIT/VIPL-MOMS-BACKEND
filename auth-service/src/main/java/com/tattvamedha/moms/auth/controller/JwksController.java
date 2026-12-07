package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.config.JwtSigningKeys;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public keys that verify MOMS tokens (JSON Web Key Set). Contains no secret: other services fetch it to check
 * signatures; only auth-service can sign.
 */
@RestController
public class JwksController {

    private final JwtSigningKeys keys;

    public JwksController(JwtSigningKeys keys) {
        this.keys = keys;
    }

    @GetMapping(value = "/.well-known/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> jwks() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePublic())
                .body(keys.publicKeys().toJSONObject(true));
    }
}
