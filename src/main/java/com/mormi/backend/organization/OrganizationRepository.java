package com.mormi.backend.organization;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<Organization, Long> {

    /** 교사가 초대코드로 기존 기관에 합류할 때의 조회. */
    Optional<Organization> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);
}
