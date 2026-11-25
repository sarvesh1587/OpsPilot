package com.opspilot.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.user.User;

/** Creates short-lived access tokens (JWT, HS256). */
@Service
class AccessTokenService {

    private final JwtEncoder jwtEncoder;
    private final AuthProperties properties;
    private final Clock clock;

    AccessTokenService(JwtEncoder jwtEncoder, AuthProperties properties, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    IssuedAccessToken issue(User user) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(user.getId().toString())          // sub = user id
                .id(UUID.randomUUID().toString())          // jti = unique token id (useful for audit logs)
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(CurrentUser.ROLE_CLAIM, user.getRole().name());
        if (user.getTenantId() != null) {
            claims.claim(CurrentUser.TENANT_CLAIM, user.getTenantId().toString()); // the ONLY source of tenant identity
        }

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new IssuedAccessToken(token, properties.accessTokenTtl().toSeconds());
    }

    record IssuedAccessToken(String value, long expiresInSeconds) {
    }
}
