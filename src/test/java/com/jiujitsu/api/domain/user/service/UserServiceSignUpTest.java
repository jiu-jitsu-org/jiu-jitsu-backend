package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.user.dto.AuthResponse;
import com.jiujitsu.api.domain.user.dto.CreateProfileRequest;
import com.jiujitsu.api.domain.user.dto.TempUserInfo;
import com.jiujitsu.api.domain.user.entity.SnsProvider;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserRole;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.factory.UserFactory;
import com.jiujitsu.api.domain.user.mapper.AuthMapper;
import com.jiujitsu.api.domain.user.mapper.UserMapper;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.sns.SnsClientFactory;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.profanity.ProfanityFilter;
import com.jiujitsu.api.global.security.JwtTokenProvider;
import com.jiujitsu.api.global.security.TokenBlacklistService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;

/**
 * 회원가입(POST /user) 재전송 · 동시 요청을 실제 트랜잭션으로 검증한다. (#307)
 * 응답을 못 받은 앱이 같은 임시 토큰으로 다시 보내면, 새로 만들지 않고 이미 가입된 회원으로 응답해야 한다.
 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({UserService.class, AuthService.class, AuthMapper.class, UserFactory.class})
class UserServiceSignUpTest {

    private static final String TEMP_TOKEN = "temp-token";

    @Autowired private UserService userService;
    @Autowired private TransactionTemplate tx;
    @Autowired private EntityManager em;

    @SpyBean private UserRepository userRepository;

    @MockBean private JwtTokenProvider jwtTokenProvider;
    @MockBean private OwnerVerificationService ownerVerificationService;
    @MockBean private TokenBlacklistService tokenBlacklistService;
    @MockBean private AuthenticationFacade authenticationFacade;
    @MockBean private SnsClientFactory snsClientFactory;
    @MockBean private UserMapper userMapper;
    @MockBean private ProfanityFilter profanityFilter;

    private String snsId;

    @BeforeEach
    void setUp() {
        // 테스트마다 다른 소셜 계정 (AFTER_CLASS 라 DB 가 테스트 사이에 비워지지 않음)
        snsId = UUID.randomUUID().toString();
        given(jwtTokenProvider.parseTemporaryToken(TEMP_TOKEN))
                .willReturn(new TempUserInfo(snsId, "user@example.com", SnsProvider.KAKAO));
        given(jwtTokenProvider.createAccessToken(anyLong(), any(), any(UserRole.class)))
                .willAnswer(inv -> "access-" + inv.getArgument(0));
        given(jwtTokenProvider.createRefreshToken(anyLong()))
                .willAnswer(inv -> "refresh-" + inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("처음 가입하는 소셜 계정이면 회원을 만들고 토큰을 준다")
    void signUp_new() {
        AuthResponse response = signUp(nickname());

        assertThat(response.isNewUser()).isFalse();
        assertThat(response.accessToken()).isEqualTo("access-" + response.userInfo().userId());
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("가입이 끝난 뒤 같은 닉네임으로 다시 보내면 닉네임 중복이 아니라 그 회원의 토큰을 준다")
    void resend_sameNickname_returnsExistingUser() {
        String nickname = nickname();
        AuthResponse first = signUp(nickname);

        AuthResponse second = signUp(nickname);

        assertThat(second.userInfo().userId()).isEqualTo(first.userInfo().userId());
        assertThat(second.accessToken()).isEqualTo("access-" + first.userInfo().userId());
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("가입이 끝난 뒤 다른 닉네임으로 다시 보내도 500 없이 그 회원의 토큰을 주고, 닉네임은 처음 것 그대로다")
    void resend_otherNickname_returnsExistingUser() {
        String nickname = nickname();
        AuthResponse first = signUp(nickname);

        AuthResponse second = signUp(nickname());

        assertThat(second.userInfo().userId()).isEqualTo(first.userInfo().userId());
        assertThat(second.userInfo().nickname()).isEqualTo(nickname);
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("그 소셜 계정이 관리자 계정이면 sns-login 과 같이 거절한다")
    void resend_admin_rejected() {
        saveExisting(UserRole.ADMIN, UserStatus.ACTIVE, null);

        assertThatThrownBy(() -> signUp(nickname()))
                .isInstanceOf(ErrorException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTHENTICATION_FAILED);
    }

    @Test
    @DisplayName("탈퇴 유예 중인 계정이면 sns-login 과 같이 복구하고 deactivatedWithinGrace=true 로 응답한다")
    void resend_deactivatedWithinGrace_restored() {
        User existing = saveExisting(UserRole.USER, UserStatus.DELETED, LocalDateTime.now().minusDays(1));

        AuthResponse response = signUp(nickname());

        assertThat(response.userInfo().userId()).isEqualTo(existing.getId());
        assertThat(response.userInfo().deactivatedWithinGrace()).isTrue();
        assertThat(statusOf(existing.getId())).isEqualTo(UserStatus.ACTIVE);
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("탈퇴 후 30일이 지난 계정이면 sns-login 과 같이 USER_ACCOUNT_EXPIRED")
    void resend_deactivatedExpired_rejected() {
        saveExisting(UserRole.USER, UserStatus.DELETED, LocalDateTime.now().minusDays(31));

        assertThatThrownBy(() -> signUp(nickname()))
                .isInstanceOf(ErrorException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.USER_ACCOUNT_EXPIRED);
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 가입이 동시에 두 번 들어와도 회원은 한 명이고 둘 다 그 회원의 토큰을 받는다 (늦은 쪽의 유니크 위반을 기존 회원으로 흡수)")
    void concurrentSignUp_createsOnce() throws Exception {
        bothSeeNoUserBeforeWriting();

        List<AuthResponse> responses = runConcurrently(2);

        assertThat(responses).extracting(r -> r.userInfo().userId()).containsOnly(responses.get(0).userInfo().userId());
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("동시 요청에서 내 snsId 확인 뒤 · 닉네임 확인 전에 먼저 온 가입이 커밋돼도, 내 닉네임에 막히지(R0003) 않고 그 회원의 토큰을 받는다")
    void concurrentSignUp_otherCommitsBeforeNicknameCheck_returnsExistingUser() throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        bothSeeNoUserBeforeWriting();
        secondNicknameCheckWaitsFor(firstDone);

        List<AuthResponse> responses = runConcurrently(2, firstDone);

        assertThat(responses).extracting(r -> r.userInfo().userId()).containsOnly(responses.get(0).userInfo().userId());
        assertThat(userRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 회원이 쓰는 닉네임이면 지금처럼 NICKNAME_DUPLICATED")
    void signUp_nicknameTakenByOther_rejected() {
        String nickname = nickname();
        tx.executeWithoutResult(s -> em.persist(User.builder()
                .snsProvider(SnsProvider.KAKAO)
                .snsId(UUID.randomUUID().toString())
                .nickname(nickname)
                .role(UserRole.USER)
                .status(UserStatus.ACTIVE)
                .build()));

        assertThatThrownBy(() -> signUp(nickname))
                .isInstanceOf(ErrorException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.NICKNAME_DUPLICATED);
        assertThat(userRows()).isZero();
    }

    @Test
    @DisplayName("유니크 위반이 아닌 무결성 오류는 삼키지 않고 그대로 던진다")
    void integrityError_notUnique_rethrown() {
        DataIntegrityViolationException notUnique = new DataIntegrityViolationException("fk",
                new SQLException("fk violation", "23503"));
        doThrow(notUnique).when(userRepository).save(any(User.class));

        assertThatThrownBy(() -> signUp(nickname())).isSameAs(notUnique);
    }

    @Test
    @DisplayName("유니크 위반인데 다시 읽어도 그 소셜 계정 회원이 없으면 그대로 던진다")
    void integrityError_uniqueButNoUser_rethrown() {
        DataIntegrityViolationException unique = new DataIntegrityViolationException("unique",
                new SQLException("unique violation", "23505"));
        doThrow(unique).when(userRepository).save(any(User.class));

        assertThatThrownBy(() -> signUp(nickname())).isSameAs(unique);
    }

    // 두 요청이 모두 "가입된 회원 없음"을 읽은 뒤에야 저장으로 넘어가게 맞춘다 → 경합을 매번 재현
    private void bothSeeNoUserBeforeWriting() {
        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger reads = new AtomicInteger();
        Answer<?> real = mockingDetails(userRepository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(invocation -> {
            Object result = real.answer(invocation);
            if (reads.getAndIncrement() < 2) {
                barrier.await(5, TimeUnit.SECONDS);
            }
            return result;
        }).when(userRepository).findBySnsProviderAndSnsId(any(), anyString());
    }

    // 닉네임 중복 확인은 먼저 온 쪽만 바로 하고, 늦은 쪽은 먼저 온 요청이 커밋된 뒤에 한다 → 늦은 쪽에 내 행이 보인다
    private void secondNicknameCheckWaitsFor(CountDownLatch firstDone) {
        AtomicInteger checks = new AtomicInteger();
        Answer<?> real = mockingDetails(userRepository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(invocation -> {
            if (checks.getAndIncrement() == 1) {
                assertThat(firstDone.await(5, TimeUnit.SECONDS)).isTrue();
            }
            return real.answer(invocation);
        }).when(userRepository).findByNickname(anyString());
    }

    private List<AuthResponse> runConcurrently(int requests) throws Exception {
        return runConcurrently(requests, new CountDownLatch(1));
    }

    // 요청이 끝날 때마다(커밋 후) done 을 내린다
    private List<AuthResponse> runConcurrently(int requests, CountDownLatch done) throws Exception {
        String nickname = nickname();
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<AuthResponse>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                futures.add(pool.submit(() -> {
                    try {
                        return signUp(nickname);
                    } finally {
                        RequestContextHolder.resetRequestAttributes();
                        done.countDown();
                    }
                }));
            }
            List<AuthResponse> responses = new ArrayList<>();
            for (Future<AuthResponse> future : futures) {
                responses.add(future.get(20, TimeUnit.SECONDS));   // 요청이 예외로 끝나면 여기서 실패
            }
            return responses;
        } finally {
            pool.shutdownNow();
        }
    }

    // 앱이 임시 토큰을 Authorization 헤더에 싣고 보내는 요청 (스레드마다 따로)
    private AuthResponse signUp(String nickname) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + TEMP_TOKEN);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return userService.createUser(new CreateProfileRequest(nickname, false));
    }

    private User saveExisting(UserRole role, UserStatus status, LocalDateTime deletedAt) {
        return tx.execute(s -> {
            User user = User.builder()
                    .snsProvider(SnsProvider.KAKAO)
                    .snsId(snsId)
                    .nickname(nickname())
                    .role(role)
                    .status(status)
                    .deletedAt(deletedAt)
                    .build();
            em.persist(user);
            return user;
        });
    }

    // 닉네임 규칙(한글·영문·숫자 2~12자)에 맞고 테스트끼리 겹치지 않는 값
    private String nickname() {
        return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private long userRows() {
        return tx.execute(s -> em.createQuery("select count(u) from User u where u.snsId = :snsId", Long.class)
                .setParameter("snsId", snsId)
                .getSingleResult());
    }

    private UserStatus statusOf(Long userId) {
        return tx.execute(s -> em.find(User.class, userId).getStatus());
    }
}
