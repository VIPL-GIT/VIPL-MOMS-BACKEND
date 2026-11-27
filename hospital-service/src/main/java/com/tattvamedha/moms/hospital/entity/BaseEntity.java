package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
@Getter @Setter @MappedSuperclass
public abstract class BaseEntity {
 @Id @Column(nullable=false,updatable=false) private UUID id;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
 @Column(name="updated_at",nullable=false) private Instant updatedAt;
 @Column(name="created_by") private UUID createdBy;
 @Column(name="updated_by") private UUID updatedBy;
 @Version @Column(nullable=false) private long version;
 @PrePersist protected void prePersist(){if(id==null)id=UUID.randomUUID();Instant n=Instant.now();if(createdAt==null)createdAt=n;updatedAt=n;}
 @PreUpdate protected void preUpdate(){updatedAt=Instant.now();}
}
