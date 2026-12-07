package com.tattvamedha.moms.hospital.config;
import java.nio.charset.StandardCharsets;import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.*;import org.springframework.security.oauth2.jose.jws.MacAlgorithm;import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;import org.springframework.security.web.SecurityFilterChain;
@Configuration @EnableMethodSecurity
public class SecurityConfig {
 @Bean SecurityFilterChain chain(HttpSecurity h,JwtAuthenticationConverter c)throws Exception{return h.csrf(x->x.disable())
  .authorizeHttpRequests(x->x.requestMatchers("/actuator/health","/actuator/info").permitAll().anyRequest().authenticated())
  .oauth2ResourceServer(x->x.jwt(j->j.jwtAuthenticationConverter(c))).build();}
 @Bean JwtDecoder decoder(@Value("${moms.security.jwt-secret}")String secret,@Value("${moms.security.jwt-issuer}")String issuer,
  @Value("${moms.security.jwt-audience}")String audience,@Value("${moms.security.jwt.legacy-user-hs256:false}")boolean legacyUserHs256,
  com.tattvamedha.moms.common.security.jwt.PlatformJwtKeys keys){
  // User tokens: RS256 from auth-service. Shared key: service tokens with internal.service only.
  return com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders.create(keys,secret,issuer,audience,legacyUserHs256);}
 @Bean JwtAuthenticationConverter converter(com.tattvamedha.moms.common.authz.EffectiveAuthoritiesConverter g){
  // Effective permissions of the request's hospital, resolved by auth-service (not the token's claim).
  var c=new JwtAuthenticationConverter();c.setJwtGrantedAuthoritiesConverter(g);return c;}
}
