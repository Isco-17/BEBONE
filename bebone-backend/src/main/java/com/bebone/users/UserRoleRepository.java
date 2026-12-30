package com.bebone.users;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {
    List<UserRole> findByUserId(Long userId);
    void deleteByUserId(Long userId);

    @Query("""
        select count(ur) > 0 from UserRole ur
        where ur.role.code = :code
          and ur.scopeType = com.bebone.users.UserRole.ScopeType.GLOBAL
          and ur.user.status = com.bebone.users.User.Status.ACTIVE
          and ur.user.id <> :excludeUserId
        """)
    boolean existsOtherActiveGlobalAdmin(@Param("code") String code, @Param("excludeUserId") Long excludeUserId);
}
