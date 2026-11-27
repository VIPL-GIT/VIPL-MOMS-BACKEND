package com.tattvamedha.moms.administration.security;
import com.tattvamedha.moms.administration.exception.ForbiddenOperationException;
import java.util.*; import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
@Component
public class JwtActorResolver {
 public CurrentActor resolve(Authentication authentication){
  if(!(authentication instanceof JwtAuthenticationToken token)||!authentication.isAuthenticated()) throw new ForbiddenOperationException("Authentication is required");
  Set<String> authorities=authentication.getAuthorities().stream().map(a->a.getAuthority()).collect(Collectors.toUnmodifiableSet());
  boolean prime=booleanClaim(token.getToken().getClaim("primeSuperAdmin"))||isPrime(token.getToken().getClaim("userType"))||containsPrime(token.getToken().getClaim("roles"));
  return new CurrentActor(uuid(token.getToken().getSubject(),"subject"),optional(token.getToken().getClaim("personId"),"personId"),optional(token.getToken().getClaim("staffId"),"staffId"),optional(token.getToken().getClaim("organizationId"),"organizationId"),optionalHospitalId(token),prime,authorities);
 }
 private UUID optionalHospitalId(JwtAuthenticationToken token){Object v=token.getToken().getClaim("hospitalId"); if(v==null)v=token.getToken().getClaim("primaryHospitalId"); return optional(v,"hospitalId");}
 private boolean booleanClaim(Object v){return Boolean.TRUE.equals(v)||(v!=null&&"true".equalsIgnoreCase(v.toString().trim()));}
 private boolean isPrime(Object v){if(v==null)return false; String n=v.toString().trim().toUpperCase(Locale.ROOT); return Set.of("PRIME_SUPER_ADMIN","PLATFORM_ADMIN","SUPER_ADMIN","ROLE_PRIME_SUPER_ADMIN","ROLE_PLATFORM_ADMIN","ROLE_SUPER_ADMIN").contains(n);}
 private boolean containsPrime(Object v){if(v==null)return false; if(v instanceof Collection<?> c)return c.stream().anyMatch(this::isPrime); for(String s:v.toString().split("[,\s]+"))if(isPrime(s))return true; return false;}
 private UUID uuid(Object v,String name){if(v==null)throw new ForbiddenOperationException("Missing JWT "+name); try{return UUID.fromString(v.toString());}catch(RuntimeException ex){throw new ForbiddenOperationException("Invalid JWT "+name);}}
 private UUID optional(Object v,String name){return v==null||v.toString().isBlank()?null:uuid(v,name);}
}
