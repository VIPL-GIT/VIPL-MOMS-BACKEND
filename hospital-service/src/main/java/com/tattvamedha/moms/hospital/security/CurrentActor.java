package com.tattvamedha.moms.hospital.security;
import java.util.*;
public record CurrentActor(UUID userId,UUID organizationId,UUID hospitalId,boolean primeSuperAdmin,Set<String> authorities){
 public boolean has(String authority){return authorities.contains(authority);}
}
