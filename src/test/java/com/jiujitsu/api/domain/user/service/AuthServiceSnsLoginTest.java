package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.file.repository.ImageFileRepository;
import com.jiujitsu.api.domain.user.dto.AuthResponse;
import com.jiujitsu.api.domain.user.dto.SnsLoginRequest;
import com.jiujitsu.api.domain.user.dto.SnsUserInfo;
import com.jiujitsu.api.domain.user.entity.SnsProvider;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserRole;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.factory.UserFactory;
import com.jiujitsu.api.domain.user.mapper.AuthMapper;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.sns.SnsClient;
import com.jiujitsu.api.domain.user.service.sns.SnsClientFactory;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 회원가입 재전송(#307)과 공유하도록 기존 회원 처리를 나눈 뒤에도 sns-login 결과가 그대로인지 확인한다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceSnsLoginTest {

    private static final String SNS_ID = "kakao-1";

    @InjectMocks private AuthService authService;

    @Mock private UserRepository userRepository;
    @Mock private ImageFileRepository imageFileRepository;
    @Mock private SnsClientFactory snsClientFactory;
    @Mock private SnsClient snsClient;
    @Mock private JwtTokenProvider jwtTokenProvider;
    @Spy private AuthMapper authMapper = new AuthMapper();
    @Spy private UserFactory userFactory = new UserFactory();

    private final SnsLoginRequest request = new SnsLoginRequest(SnsProvider.KAKAO, "sns-access-token");

    @BeforeEach
    void setUp() {
        when(snsClientFactory.getClient(SnsProvider.KAKAO)).thenReturn(snsClient);
        when(snsClient.getUserInfo("sns-access-token"))
                .thenReturn(new SnsUserInfo(SNS_ID, "user@example.com", "카카오닉네임"));
        when(jwtTokenProvider.createAccessToken(anyLong(), eq("user@example.com"), eq(UserRole.USER))).thenReturn("access");
        when(jwtTokenProvider.createRefreshToken(anyLong())).thenReturn("refresh");
    }

    @Test
    @DisplayName("기존 회원이면 SNS 닉네임으로 갱신하고 토큰을 준다")
    void existingUser_updatesProfileAndIssuesTokens() {
        User user = existing(UserRole.USER, UserStatus.ACTIVE, null);

        AuthResponse response = authService.snsLogin(request);

        assertThat(response.isNewUser()).isFalse();
        assertThat(response.accessToken()).isEqualTo("access");
        assertThat(response.refreshToken()).isEqualTo("refresh");
        assertThat(response.userInfo().deactivatedWithinGrace()).isFalse();
        assertThat(user.getNickname()).isEqualTo("카카오닉네임");
    }

    @Test
    @DisplayName("관리자 계정이면 AUTHENTICATION_FAILED")
    void admin_rejected() {
        existing(UserRole.ADMIN, UserStatus.ACTIVE, null);

        assertThatThrownBy(() -> authService.snsLogin(request))
                .isInstanceOf(ErrorException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTHENTICATION_FAILED);
    }

    @Test
    @DisplayName("탈퇴 유예 중이면 복구하고 deactivatedWithinGrace=true")
    void deactivatedWithinGrace_restored() {
        User user = existing(UserRole.USER, UserStatus.DELETED, LocalDateTime.now().minusDays(1));

        AuthResponse response = authService.snsLogin(request);

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.userInfo().deactivatedWithinGrace()).isTrue();
    }

    @Test
    @DisplayName("탈퇴 후 30일이 지났으면 USER_ACCOUNT_EXPIRED")
    void deactivatedExpired_rejected() {
        existing(UserRole.USER, UserStatus.DELETED, LocalDateTime.now().minusDays(31));

        assertThatThrownBy(() -> authService.snsLogin(request))
                .isInstanceOf(ErrorException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.USER_ACCOUNT_EXPIRED);
    }

    private User existing(UserRole role, UserStatus status, LocalDateTime deletedAt) {
        User user = User.builder()
                .id(1L)
                .email("user@example.com")
                .nickname("처음닉네임")
                .snsProvider(SnsProvider.KAKAO)
                .snsId(SNS_ID)
                .role(role)
                .status(status)
                .deletedAt(deletedAt)
                .build();
        when(userRepository.findBySnsProviderAndSnsId(SnsProvider.KAKAO, SNS_ID)).thenReturn(Optional.of(user));
        return user;
    }
}
