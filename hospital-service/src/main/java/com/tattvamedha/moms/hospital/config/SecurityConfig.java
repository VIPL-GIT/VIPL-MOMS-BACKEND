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
  @Value("${moms.security.jwt-audience}")String audience){
  var key=new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256");NimbusJwtDecoder d=NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
  d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),new AudienceValidator(audience)));return d;}
 @Bean JwtAuthenticationConverter converter(com.tattvamedha.moms.common.authz.EffectiveAuthoritiesConverter g){
  // Effective permissions of the request's hospital, resolved by auth-service (not the token's claim).
  var c=new JwtAuthenticationConverter();c.setJwtGrantedAuthoritiesConverter(g);return c;}
}
