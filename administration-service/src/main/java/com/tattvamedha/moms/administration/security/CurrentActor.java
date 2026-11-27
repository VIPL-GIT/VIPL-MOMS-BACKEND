package com.tattvamedha.moms.administration.security;
import java.util.Set; import java.util.UUID;
public record CurrentActor(UUID userId,UUID personId,UUID staffId,UUID organizationId,UUID hospitalId,boolean primeSuperAdmin,Set<String> authorities) {
 public boolean has(String authority){return authorities.contains(authority);}
 public boolean hasAny(String... values){ for(String value:values) if(has(value)) return true; return false; }
}
