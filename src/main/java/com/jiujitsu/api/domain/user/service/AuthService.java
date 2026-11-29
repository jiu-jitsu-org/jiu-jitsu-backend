package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.file.ImageFile;
import com.jiujitsu.api.domain.file.ImageFileStatus;
import com.jiujitsu.api.domain.file.repository.ImageFileRepository;
import com.jiujitsu.api.domain.user.dto.*;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserRole;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.factory.UserFactory;
import com.jiujitsu.api.domain.user.mapper.AuthMapper;
import com.jiujitsu.api.domain.user.repository.UserAppInfoRepository;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.sns.SnsClient;
import com.jiujitsu.api.domain.user.service.sns.SnsClientFactory;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.security.JwtTokenProvider;
import com.jiujitsu.api.global.security.TokenBlacklistService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static org.apache.commons.lang3.StringUtils.isBlank;

@Service
@RequiredArgsConstructor
@Transactional
public class AuthService {

    private final UserRepository userRepository;
    private final ImageFileRepository imageFileRepository;
    private final SnsClientFactory snsClientFactory;
    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;
    private final AuthMapper authMapper;
    private final UserFactory userFactory;
    private final UserAppInfoRepository userAppInfoRepository;

    // 테스트 로그인
    public AuthResponse testLogin(SnsLoginRequest request) {
        User user = userRepository.findBySnsProviderAndNickname(request.snsProvider(), request.accessToken())
                .orElseThrow();

        // 토큰 생성
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

        // 응답 세팅
        return authMapper.toAccessResponse(
                accessToken,
                refreshToken,
                userFactory.createUserInfo(user, false)
        );
    }
    /**
     * SNS Login - 로그인 분리
     */
    public AuthResponse snsLogin(SnsLoginRequest request) {
        // SNS 사용자 정보 조회
        SnsUserInfo snsUserInfo = getSnsUserInfo(request);

        // response 세팅
        return userRepository
                .findBySnsProviderAndSnsId(request.snsProvider(), snsUserInfo.getSnsId())
                .map(user -> handleExistingUser(user, snsUserInfo)) // 기존회원 처리
                .orElseGet(() -> handleNewUser(request, snsUserInfo));  // 신규회원 처리
    }

    /**
     * SNS 로그인 - snsUserInfo 조회
     */
    private SnsUserInfo getSnsUserInfo(SnsLoginRequest request) {
        SnsClient snsClient = snsClientFactory.getClient(request.snsProvider());
        return snsClient.getUserInfo(request.accessToken());
    }

    /**
     * SNS 로그인 - 기존 유저 처리
     */
    private AuthResponse handleExistingUser(User user, SnsUserInfo snsUserInfo) {
        // 관리자 · 탈퇴회원 확인
        boolean deactivatedWithinGrace = admitExistingUser(user);

        // 회원정보 업데이트
        updateUserInfo(user, snsUserInfo);

        return issueTokens(user, deactivatedWithinGrace);
    }

    /**
     * 이미 가입된 회원으로 로그인시켜도 되는지 확인 (sns-login · 회원가입 재전송 공통 — #307)
     * - 관리자 계정은 유저 로그인 불가
     * - 탈퇴 유예 중이면 복구하고 true, 유예가 지났으면 USER_ACCOUNT_EXPIRED
     */
    public boolean admitExistingUser(User user) {
        if (user.getRole() == UserRole.ADMIN) {
            throw new ErrorException(ErrorCode.AUTHENTICATION_FAILED);
        }
        return handleUserStatus(user);
    }

    /**
     * 로그인 토큰 발급 + AuthResponse 생성 (sns-login · 회원가입 공통)
     */
    public AuthResponse issueTokens(User user, boolean deactivatedWithinGrace) {
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

        return authMapper.toAccessResponse(
                accessToken,
                refreshToken,
                userFactory.createUserInfo(user, deactivatedWithinGrace)
        );
    }

    /**
     * SNS 로그인 - 탈퇴/복구
     */
    private boolean handleUserStatus(User user) {
        if (user.getStatus() != UserStatus.DELETED) {
            return false;
        }

        if (!user.isWithinGracePeriod()) {
            throw new ErrorException(ErrorCode.USER_ACCOUNT_EXPIRED);
        }

        user.updateStatus(UserStatus.ACTIVE);
        return true;
    }

    /**
     * SNS 로그인 - 신규 유저 처리
     */
    private AuthResponse handleNewUser(SnsLoginRequest request, SnsUserInfo snsUserInfo) {
        String tempToken = jwtTokenProvider.createTemporaryToken(
                snsUserInfo.getSnsId(),
                snsUserInfo.getEmail(),
                request.snsProvider()
        );

        return authMapper.toTempResponse(tempToken);
    }

    /**
     * 프로필 정보 업데이트
     */
    private void updateUserInfo(User user, SnsUserInfo snsUserInfo) {
        boolean nicknameChanged = snsUserInfo.getNickname() != null
                && !snsUserInfo.getNickname().equals(user.getNickname());

        String currentImageUrl = user.getProfileImageFile() != null
                ? user.getProfileImageFile().getImageUrl() : null;
        boolean imageChanged = snsUserInfo.getProfileImageUrl() != null
                && !snsUserInfo.getProfileImageUrl().equals(currentImageUrl);

        if (!nicknameChanged && !imageChanged) return;

        ImageFile newProfileImageFile = null;
        if (imageChanged) {
            newProfileImageFile = imageFileRepository.save(ImageFile.builder()
                    .imageUrl(snsUserInfo.getProfileImageUrl())
                    .status(ImageFileStatus.ACTIVE)
                    .build());
        }
        user.updateProfile(snsUserInfo.getNickname(), newProfileImageFile);
    }

    /**
     * 토큰 갱신
     */
    public AuthResponse refreshToken(String refreshToken) {
        Long userId = validateAndExtractUserId(refreshToken);

        // 사용자 정보 조회
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ErrorException(ErrorCode.USER_NOT_FOUND));

        // 탈퇴 유예 중인 계정 거절 (안 A: 세션 종료 → 재로그인 시 탈퇴 취소 가능 — #305)
        if (user.getStatus() == UserStatus.DELETED) {
            throw new ErrorException(ErrorCode.USER_NOT_FOUND);
        }

        // 새로운 토큰 생성
        String newAccessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail(), user.getRole());
        String newRefreshToken = jwtTokenProvider.createRefreshToken(user.getId());

        // 응답 생성
        UserInfo userInfo = userFactory.createUserInfo(user, false);

        return authMapper.toAccessResponse(newAccessToken, newRefreshToken, userInfo);
    }

    public Long validateAndExtractUserId(String refreshToken) {
        // 리프레시 토큰 검증
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new ErrorException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        // 블랙리스트 확인 (로그아웃된 기기의 refresh 토큰 차단 — #305)
        if (tokenBlacklistService.isBlacklisted(refreshToken)) {
            throw new ErrorException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        // 토큰 타입 확인
        String tokenType = jwtTokenProvider.getTokenTypeFromToken(refreshToken);
        if (!"refresh".equals(tokenType)) {
            throw new ErrorException(ErrorCode.NOT_MATCH_CATEGORY);
        }

        return jwtTokenProvider.getUserIdFromToken(refreshToken);
    }

    public LogoutResponse logout(LogoutRequest request) {
        processLogoutToken(request.accessToken());
        processLogoutToken(request.refreshToken());

        // FCM 토큰이 전달된 경우 해당 기기의 푸시 토큰을 삭제
        if (!isBlank(request.fcmToken()) && jwtTokenProvider.validateToken(request.accessToken())) {
            Long userId = jwtTokenProvider.getUserIdFromToken(request.accessToken());
            userAppInfoRepository.findByTokenAndUserId(request.fcmToken(), userId)
                    .ifPresent(userAppInfoRepository::delete);
        }

        return authMapper.toLogoutResponse();
    }

    private void processLogoutToken(String token) {
        if (isBlank(token)) {
            return;
        }

        if (!jwtTokenProvider.validateToken(token)) {
            return;
        }
        tokenBlacklistService.blacklistToken(token);
    }
}
