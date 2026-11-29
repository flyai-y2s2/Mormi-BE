package com.mormi.backend.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 파일럿 참여 기관(학교·센터). 새 기관을 만든 교사가 받은 초대코드를 공유해야
 * 다른 교사가 같은 기관에 합류한다. 이름은 표시용이라 중복될 수 있다.
 */
@Entity
@Table(name = "organizations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Organization {

    public static final int INVITE_CODE_LENGTH = 10;
    // 0/O, 1/I/L 처럼 손으로 옮겨 적을 때 헷갈리는 글자를 뺐다.
    private static final String INVITE_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "invite_code", nullable = false, unique = true, length = INVITE_CODE_LENGTH)
    private String inviteCode;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private OffsetDateTime createdAt;

    public static Organization of(String name, String inviteCode) {
        Organization organization = new Organization();
        organization.name = name;
        organization.inviteCode = inviteCode;
        return organization;
    }

    public static String newInviteCode() {
        StringBuilder code = new StringBuilder(INVITE_CODE_LENGTH);
        for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
            code.append(INVITE_CODE_ALPHABET.charAt(RANDOM.nextInt(INVITE_CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** 공백, 붙임표, 소문자로 입력해도 같은 코드로 본다. */
    public static String normalizeInviteCode(String raw) {
        return raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(java.util.Locale.ROOT);
    }
}
