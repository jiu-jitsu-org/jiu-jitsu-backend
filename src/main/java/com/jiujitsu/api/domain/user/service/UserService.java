package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.file.ImageFile;
import com.jiujitsu.api.domain.file.repository.ImageFileRepository;
import com.jiujitsu.api.domain.notice.entity.UserNoticeSetting;
import com.jiujitsu.api.domain.notice.repository.UserNoticeSettingRepository;
import com.jiujitsu.api.domain.user.dto.*;
import com.jiujitsu.api.domain.user.entity.*;
import com.jiujitsu.api.domain.user.factory.UserFactory;
import com.jiujitsu.api.domain.user.mapper.UserMapper;
import com.jiujitsu.api.domain.user.repository.UserAppInfoRepository;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.sns.SnsClient;
import com.jiujitsu.api.domain.user.service.sns.SnsClientFactory;
import com.jiujitsu.api.domain.user.service.SuspensionGuard;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.profanity.ProfanityFilter;
import com.jiujitsu.api.global.security.JwtTokenProvider;
import com.jiujitsu.api.global.security.TokenBlacklistService;
import com.jiujitsu.api.global.util.ConstraintViolationUtil;
import com.jiujitsu.api.global.util.AuthenticationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final ImageFileRepository imageFileRepository;
    private final OwnerVerificationService ownerVerificationService;
    private final UserAppInfoRepository userAppInfoRepository;
    private final UserNoticeSettingRepository userNoticeSettingRepository;
    private final TokenBlacklistService tokenBlacklistService;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationFacade authenticationFacade;
    private final SuspensionGuard suspensionGuard;
    private final SnsClientFactory snsClientFactory;
    private final UserFactory userFactory;
    private final UserMapper userMapper;
    private final ProfanityFilter profanityFilter;
    private final AuthService authService;
    private final TransactionTemplate transactionTemplate;

    /**
     * 회원가입
     * 이미 가입된 소셜 계정이면 새로 만들지 않고 그 회원으로 로그인 응답한다 (#307).
     * 가입은 끝났는데 앱이 응답을 못 받아(시간 초과 · 연결 끊김) 같은 임시 토큰으로 다시 보내도 같은 결과가 나오게 하기 위함.
     * 같은 가입이 동시에 들어오면 늦은 쪽은 두 곳에서 막힐 수 있다. 둘 다 먼저 만들어진 회원으로 응답한다
     * - 먼저 온 가입이 내 닉네임 확인 전에 커밋됨 → 내 닉네임에 막힘 (NICKNAME_DUPLICATED)
     * - 먼저 온 가입이 내 닉네임 확인 뒤에 커밋됨(또는 내 저장 시점에 커밋 대기 중) → sns_id 유니크 위반
     * 에러가 난 트랜잭션은 다시 쓸 수 없으므로(PostgreSQL) TransactionTemplate 으로 나눠 실행한다 (신고 · 좋아요와 같음)
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AuthResponse createUser(CreateProfileRequest createProfileRequest) {
        // 임시 유저 정보
        String tempToken = AuthenticationUtil.getCurrentToken()
                .orElseThrow(() -> new ErrorException(ErrorCode.NO_TOKEN));

        TempUserInfo tempUserInfo = jwtTokenProvider.parseTemporaryToken(tempToken);

        try {
            return transactionTemplate.execute(status -> signUpOrLogin(tempUserInfo, createProfileRequest));
        } catch (DataIntegrityViolationException e) {
            // 유니크 위반이 아니면(FK · CHECK 등) 그대로 드러낸다
            if (!ConstraintViolationUtil.isUniqueViolation(e)) {
                throw e;
            }
            return loginIfAlreadySignedUp(tempUserInfo, e);
        } catch (ErrorException e) {
            if (e.getErrorCode() != ErrorCode.NICKNAME_DUPLICATED) {
                throw e;
            }
            return loginIfAlreadySignedUp(tempUserInfo, e);
        }
    }

    /**
     * 회원가입 - 동시 요청 충돌 뒤 새 트랜잭션에서 다시 읽어, 그 소셜 계정 회원이 있으면 그 회원으로 응답한다.
     * 없으면 동시 가입이 아니다(다른 사람이 쓰는 닉네임 등) → 원래 오류를 그대로 던진다
     */
    private AuthResponse loginIfAlreadySignedUp(TempUserInfo tempUserInfo, RuntimeException original) {
        return transactionTemplate.execute(status -> userRepository
                .findBySnsProviderAndSnsId(tempUserInfo.snsProvider(), tempUserInfo.snsId())
                .map(user -> {
                    log.info("회원가입 동시 요청 충돌 → 기존 회원으로 응답 userId={} cause={}",
                            user.getId(), original.getClass().getSimpleName());
                    return loginExistingUser(user);
                })
                .orElseThrow(() -> original));
    }

    /**
     * 회원가입 - 가입된 소셜 계정이면 그 회원으로 로그인, 아니면 신규 생성
     */
    private AuthResponse signUpOrLogin(TempUserInfo tempUserInfo, CreateProfileRequest createProfileRequest) {
        // 재전송: 본문(닉네임 · 마케팅 동의)은 무시한다. 닉네임 검증보다 먼저 봐야 내 닉네임에 막히지(R0003) 않는다
        Optional<User> existingUser = userRepository.findBySnsProviderAndSnsId(
                tempUserInfo.snsProvider(), tempUserInfo.snsId());
        if (existingUser.isPresent()) {
            return loginExistingUser(existingUser.get());
        }

        // 닉네임 valid 체크
        String nickname = StringUtils.trimToEmpty(createProfileRequest.nickname());
        validateNickname(nickname);

        // 마케팅 수신 동의 여부 (미전달 시 미동의로 처리)
        boolean isMarketingAgreed = Boolean.TRUE.equals(createProfileRequest.isMarketingAgreed());

        // 회원정보 생성
        User user = createNewUser(tempUserInfo, nickname, isMarketingAgreed);

        // 응답 생성(토큰 생성). 새 회원이라 탈퇴 복구 아님(deactivatedWithinGrace=false)
        return authService.issueTokens(user, false);
    }

    /**
     * 회원가입 - 이미 가입된 회원으로 응답 (관리자 · 탈퇴 처리는 sns-login 과 같음)
     */
    private AuthResponse loginExistingUser(User user) {
        boolean deactivatedWithinGrace = authService.admitExistingUser(user);
        return authService.issueTokens(user, deactivatedWithinGrace);
    }

    /**
     * 회원가입 - 신규 user 생성
     */
    private User createNewUser(TempUserInfo tempUserInfo, String nickname, boolean isMarketingAgreed) {
        User user = userFactory.createNewUser(
                tempUserInfo.snsProvider(),
                new SnsUserInfo(
                        tempUserInfo.snsId(),
                        tempUserInfo.email(),
                        nickname
                )
        );

        UserNoticeSetting userNoticeSetting = userNoticeSettingRepository.save(
                new UserNoticeSetting(user, isMarketingAgreed));
        user.setUserNoticeSetting(userNoticeSetting);
        return userRepository.save(user);
    }

    /**
     * 사용자 프로필 조회
     */
    public UserProfileResponse getUserProfile() {
        // 사용자 조회
        return toUserProfileResponse(authenticationFacade.getCurrentUser());
    }

    /**
     * 사용자 닉네임 수정
     */
    public UserProfileResponse updateProfileNickname(String nickname) {
        // 사용자 조회
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);

        // 닉네임 중복체크
        validateNickname(nickname);
        // 프로필 업데이트
        user.updateNickname(nickname);

        return toUserProfileResponse(user);
    }

    /**
     * 사용자 프로필 이미지 수정
     */
    public UserProfileResponse updateProfileImage(Long imageFileId) {
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);
        ImageFile imageFile = imageFileRepository.findById(imageFileId)
                .orElseThrow(() -> new ErrorException(ErrorCode.IMAGE_FILE_NOT_FOUND));
        imageFile.activate();
        user.updateProfileImage(imageFile);
        return toUserProfileResponse(user);
    }

    /**
     * 회원 비활성화
     *
     * @param authorizationCode Apple 전용: iOS Sign in with Apple 시 발급된 authorization_code.
     *                          Kakao/Google은 null 전달.
     */
    public void deactivateUser(String authorizationCode) {
        // 사용자 조회
        User user = authenticationFacade.getCurrentUser();

        // 이미 탈퇴한 사용자인 경우
        if (user.getStatus() == UserStatus.DELETED) {
            throw new ErrorException(ErrorCode.USER_ALREADY_DEACTIVATED);
        }

        // SNS 연결 해제 (실패해도 탈퇴는 계속 진행)
        try {
            SnsClient snsClient = snsClientFactory.getClient(user.getSnsProvider());
            snsClient.unlink(user.getSnsId(), authorizationCode);
        } catch (Exception e) {
            log.error("SNS 연결 해제 실패 (탈퇴는 계속 진행): userId={}, provider={}",
                    user.getId(), user.getSnsProvider(), e);
        }

        // 현재 사용자의 JWT 토큰을 블랙리스트에 추가
        String token = AuthenticationUtil.getCurrentToken()
                .orElseThrow(() -> new ErrorException(ErrorCode.NO_TOKEN));

        tokenBlacklistService.blacklistToken(token);

        // 푸시 토큰·기기 정보 즉시 삭제 (유예 기간 중 FCM 발송 방지)
        user.getAppInfos().clear();

        // 사용자 상태를 DELETED로 변경 (soft delete)
        user.updateStatus(UserStatus.DELETED);
    }

    /**
     * 회원 활성화
     */
    public boolean reactivateUserIfWithinGracePeriod(User user) {
        if (user.getStatus() == UserStatus.DELETED && user.isWithinGracePeriod()) {
            user.updateStatus(UserStatus.ACTIVE);
            return true;
        }
        return false;
    }

    /**
     * 관리자 - 계정 구분 변경
     */
    public void updateAccountType(Long userId, AccountType accountType) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ErrorException(ErrorCode.USER_NOT_FOUND));
        user.updateAccountType(accountType);
    }

    private UserProfileResponse toUserProfileResponse(User user) {
        return userMapper.toUserProfileResponse(user, ownerVerificationService.findLatest(user));
    }

    /**
     * 닉네임 유효성 체크
     */
    public void validateNickname(String nickname) {
        // 유효성 체크
        String pattern = "^[가-힣a-zA-Z0-9]{2,12}$";
        if (!nickname.matches(pattern)) {
            throw new ErrorException(ErrorCode.NICKNAME_VALIDATION);
        }
        // 금칙어 체크 (#237)
        profanityFilter.validate(nickname);
        // 중복 체크
        if (userRepository.findByNickname(nickname).isPresent()) {
            throw new ErrorException(ErrorCode.NICKNAME_DUPLICATED);
        }
    }

    /**
     * 앱 정보 등록
     */
    public void insertUserAppInfo(UserAppInfoRequest userAppInfoRequest) {
        // 사용자 조회
        User user = authenticationFacade.getCurrentUser();

        List<UserAppInfo> userAppInfos = user.getAppInfos();
        Optional<UserAppInfo> userAppInfoOptional = userAppInfos.stream()
                .filter(info -> Objects.equals(userAppInfoRequest.getFcmToken(), info.getToken()))
                .findFirst();

        // 다른 계정에 등록된 같은 token 또는 deviceId를 먼저 정리 (한 토큰 = 한 계정 보장)
        userAppInfoRepository.deleteByTokenAndUserIdNot(userAppInfoRequest.getFcmToken(), user.getId());
        userAppInfoRepository.deleteByDeviceIdAndUserIdNot(userAppInfoRequest.getDeviceId(), user.getId());

        if (userAppInfoOptional.isPresent()) {
            // 동일한 fcm 토큰 있는 경우
            UserAppInfo userAppInfo = userAppInfoOptional.get();
            if (!Objects.equals(userAppInfo.getOsVersion(), userAppInfoRequest.getOsVersion())) {
                userAppInfo.changeOsVersion(userAppInfoRequest.getOsVersion());
                userAppInfoRepository.save(userAppInfo);
            }
        } else {
            // 현재 계정 내 같은 deviceId 중복 행 삭제
            List<UserAppInfo> duplicateDevice = userAppInfos.stream()
                    .filter(info -> Objects.equals(info.getDeviceId(), userAppInfoRequest.getDeviceId()))
                    .toList();

            // 컬렉션에서 제거 → orphanRemoval이 DELETE를 처리 (#285)
            user.getAppInfos().removeAll(duplicateDevice);

            // 동일한 fcm 토큰 없는 경우 신규 등록
            UserAppInfo userAppInfo = userAppInfoRequest.toEntity();
            userAppInfo.assignUser(user);

            userAppInfoRepository.save(userAppInfo);
        }
    }

    public List<UserAppInfoResponse> getUserAppInfo() {
        User user = authenticationFacade.getCurrentUser();

        return user.getAppInfos().stream()
                .map(info -> UserAppInfoResponse.toResponse(info, user.getNickname()))
                .toList();
    }

    public List<UserAppInfoResponse> getUserAppInfoByNickname(String nickname) {
        User user = userRepository.findByNickname(StringUtils.trimToEmpty(nickname))
                .orElseThrow(() -> new ErrorException(ErrorCode.USER_NOT_FOUND));
        List<UserAppInfoResponse> result = new ArrayList<>();
        for (UserAppInfo appInfo : user.getAppInfos()) {
            result.add(
                    UserAppInfoResponse.toResponse(appInfo, user.getNickname())
            );
        }

        return result;
    }
}