package com.yourco.agro.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
  Optional<AppUser> findByEmail(String email);

  // A scalar read bypasses the persistence context, so a hash changed by another transaction is visible.
  @Query("select u.passwordHash from AppUser u where u.id = :userId")
  Optional<String> findPasswordHash(@Param("userId") Long userId);

  @Modifying
  @Query("update AppUser u set u.passwordHash = :newHash where u.id = :userId and u.passwordHash = :currentHash")
  int replacePasswordHash(@Param("userId") Long userId, @Param("currentHash") String currentHash,
                          @Param("newHash") String newHash);
}
