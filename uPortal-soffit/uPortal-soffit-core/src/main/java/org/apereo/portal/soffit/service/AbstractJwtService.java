/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.soffit.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import jakarta.annotation.PostConstruct;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.soffit.ITokenizable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/**
 * Base class for services that produce JASON Web Tokens.
 *
 * @since 5.0
 */
public class AbstractJwtService {

    public static final String JWT_ISSUER = "Soffit";

    public static final String SIGNATURE_KEY_PROPERTY = "org.apereo.portal.soffit.jwt.signatureKey";
    public static final String DEFAULT_SIGNATURE_KEY =
            "CHANGEMEBx0myZ/pv/e7+xrdDLYGC1iIzSa6Uw5CPpH0KCCS1deESk3v+b+LYMz1ks57tjFb9vudpSCyRKXO5TeEBc45rfMyGtkRa1zri+hukZIAfgrvCbFixpCBxBusRs+uhXRuLxOe6k77VE+EMM4jVJArtNBgVPyV7iOC05kHNiYIGgs=";

    // Kept for backwards compatibility -- this is part of an API
    public static final String ENCRYPTION_PASSWORD_PROPERTY =
            JwtEncryptor.ENCRYPTION_PASSWORD_PROPERTY;
    public static final String DEFAULT_ENCRYPTION_PASSWORD =
            JwtEncryptor.DEFAULT_ENCRYPTION_PASSWORD;

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    @Value("${" + SIGNATURE_KEY_PROPERTY + ":" + DEFAULT_SIGNATURE_KEY + "}")
    private String signatureKey;

    private SecretKey secretKey;

    @Autowired private JwtEncryptor jwtEncryptor;

    @Autowired private JwtSignatureAlgorithmFactory algorithmFactory;

    @PostConstruct
    public void init() {

        // Signature Key
        if (StringUtils.isBlank(signatureKey)) {
            logger.error("The value of required property {} is blank", SIGNATURE_KEY_PROPERTY);
            throw new IllegalStateException("Missing property " + SIGNATURE_KEY_PROPERTY);
        } else if (DEFAULT_SIGNATURE_KEY.equals(signatureKey)) {
            logger.warn(
                    "Property {} is using the deafult value;  please change it",
                    SIGNATURE_KEY_PROPERTY);
        }
        secretKey = deriveKey(signatureKey);
    }

    /**
     * Derives the HMAC signing key, translating jjwt's key-strength failure into a message that
     * names the offending property. Since jjwt 0.12 the key is derived eagerly (here, at context
     * startup) rather than lazily on first token use, so an undersized key now prevents the portal
     * from starting -- and jjwt's own message does not mention {@value #SIGNATURE_KEY_PROPERTY}.
     */
    public static SecretKey deriveKey(String signatureKey) {
        try {
            return Keys.hmacShaKeyFor(Decoders.BASE64.decode(signatureKey));
        } catch (WeakKeyException e) {
            throw new IllegalStateException(
                    "The value of property "
                            + SIGNATURE_KEY_PROPERTY
                            + " is too short;  it must be at least 256 bits (32 bytes) once"
                            + " BASE64-decoded",
                    e);
        }
    }

    protected Map<String, Object> createClaims(
            Class<? extends ITokenizable> clazz, String username, Date expires) {

        final Map<String, Object> result = new HashMap<>();
        result.put(Claims.ISSUER, JWT_ISSUER);
        result.put(Claims.SUBJECT, username);
        result.put(Claims.EXPIRATION, expires);
        result.put(Claims.ISSUED_AT, new Date());
        result.put(Claims.ID, UUID.randomUUID().toString());
        result.put(JwtClaims.CLASS.getName(), clazz.getName());

        return result;
    }

    protected String generateEncryptedToken(Map<String, Object> claims) {

        final String jwt =
                Jwts.builder()
                        .claims()
                        .add(claims)
                        .and()
                        .signWith(secretKey, algorithmFactory.getAlgorithm())
                        .compact();

        return jwtEncryptor.encryptIfConfigured(jwt);
    }

    protected Jws<Claims> parseEncryptedToken(
            String encryptedToken, Class<? extends ITokenizable> clazz) {

        String jwt = jwtEncryptor.decryptIfConfigured(encryptedToken);

        final Jws<Claims> result =
                Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(jwt);

        // Token expired?
        final Date expires = result.getPayload().getExpiration();
        if (expires.before(new Date())) {
            final String msg = "The specified token is expired:  " + result;
            throw new SecurityException(msg);
        }

        // Sanity check
        final String s = (String) result.getPayload().get(JwtClaims.CLASS.getName());
        if (!clazz.getName().equals(s)) {
            // Opportunity for future versioning of the data model... needs work
            String msg =
                    "Token class mismatch;  expected '" + clazz.getName() + "' but was '" + s + "'";
            throw new RuntimeException(msg);
        }

        return result;
    }
}
