package com.jiujitsu.api.domain.community.content.service;

import com.jiujitsu.api.domain.community.content.dto.ContentLikeResponse;
import com.jiujitsu.api.domain.community.content.dto.ContentSaveResponse;
import com.jiujitsu.api.domain.community.content.dto.ContentViewResponse;
import com.jiujitsu.api.domain.community.content.entity.Content;
import com.jiujitsu.api.domain.community.content.entity.ContentLike;
import com.jiujitsu.api.domain.community.content.entity.ContentSave;
import com.jiujitsu.api.domain.community.content.entity.ContentType;
import com.jiujitsu.api.domain.community.content.mapper.ContentLikeMapper;
import com.jiujitsu.api.domain.community.content.mapper.ContentSaveMapper;
import com.jiujitsu.api.domain.community.content.repository.ContentLikeRepository;
import com.jiujitsu.api.domain.community.content.repository.ContentRepository;
import com.jiujitsu.api.domain.community.content.repository.ContentSaveRepository;
import com.jiujitsu.api.domain.notice.event.LikeNoticeEvent;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.service.AuthenticationFacade;
import com.jiujitsu.api.domain.user.service.SuspensionGuard;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.fcm.entity.FcmPushType;
import com.jiujitsu.api.global.util.ConstraintViolationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ContentService {
    private final TransactionTemplate transactionTemplate;
    private final AuthenticationFacade authenticationFacade;
    private final SuspensionGuard suspensionGuard;
    private final ContentRepository contentRepository;
    private final ContentLikeRepository contentLikeRepository;
    private final ContentLikeMapper contentLikeMapper;
    private final ContentSaveRepository contentSaveRepository;
    private final ContentSaveMapper contentSaveMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 조회수 올리기 ('봤음', #249) — 글 · 밸런스 게임 공통. 대상이 볼 수 있는지는 부르는 쪽이 확인한다
     * DB 에서 +1 이라 동시에 열어도 덜 세지 않고, 수정자 · 수정 시각은 바뀌지 않는다
     *
     * @param authorOnce 작성자 본인이면 true — 첫 1회만 센다
     */
    public ContentViewResponse increaseViewCount(Long contentId, boolean authorOnce) {
        if (authorOnce) {
            contentRepository.incrementViewCountForAuthor(contentId);
        } else {
            contentRepository.incrementViewCount(contentId);
        }
        return new ContentViewResponse(contentId, contentRepository.findViewCountById(contentId));
    }

    /**
     * 게시물 좋아요 등록/삭제
     * 같은 사람의 요청이 동시에 들어와 늦은 쪽이 (게시글, 사람) 유니크 제약에 걸리면,
     * 롤백하고 새 트랜잭션에서 지금 상태로 응답한다 (댓글 좋아요와 같음, #199)
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ContentLikeResponse like(Long id) {
        try {
            return transactionTemplate.execute(status -> toggleLike(id));
        } catch (DataIntegrityViolationException e) {
            // 이 트랜잭션이 쓰는 유니크는 (게시글, 사람)뿐이다 (PK 는 IDENTITY 라 충돌하지 않는다는 전제) → 유니크 위반이면 동시 요청.
            // 그 밖의 위반(FK 등)은 그대로 드러낸다. 전제가 깨진 경우(PK 시퀀스 어긋남 등)를 추적할 수 있게 원인을 남긴다
            if (!ConstraintViolationUtil.isUniqueViolation(e)) {
                throw e;
            }
            log.info("게시글 좋아요 동시 요청 충돌 → 지금 상태로 응답 contentId={} cause={}",
                    id, e.getMostSpecificCause().getMessage());
            return transactionTemplate.execute(status -> currentLike(id));
        }
    }

    private ContentLikeResponse toggleLike(Long id) {
        // 로그인 유저 정보 조회
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);

        // 게시물 조회
        Content content = contentRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        // 기존 좋아요 조회
        ContentLike newLike = null;
        if (contentLikeRepository.existsByContentIdAndCreatedById(id, user.getId())) {
            // 좋아요 취소
            contentLikeRepository.deleteAllByContentIdAndCreatedById(id, user.getId());
        } else {
            // 좋아요 등록
            newLike = ContentLike.builder().content(content).build();
            contentLikeRepository.save(newLike);

            // 글쓴이 알림을 받는 컨텐츠만 (밸런스 게임 제외, ContentType#notifiesWriter)
            // getCreatedBy() == null: 작성자가 영구 삭제된 경우 — 알림만 건너뜀 (#240)
            if (content.getContentType().isNotifiesWriter()
                    && content.getCreatedBy() != null
                    && !Objects.equals(user.getId(), content.getCreatedBy().getId())) {
                // 알림은 커밋 뒤 개수 기준으로 처리한다 (#196, LikeNoticeService)
                eventPublisher.publishEvent(new LikeNoticeEvent(
                        content.getCreatedBy().getId(),
                        content.getId(),
                        null,
                        FcmPushType.CONTENTS_LIKE,
                        Map.of("type", content.getContentType().getPushActionType().name(),
                               "data", content.getId().toString())
                ));
            }
        }

        long likeCount = getContentLikeCount(List.of(content.getId()))
                .getOrDefault(content.getId(), 0L);

        return contentLikeMapper.toContentLikeResponse(content, newLike != null, likeCount);
    }

    // 동시 요청이 먼저 좋아요를 저장해 유니크 제약에 걸린 경우 → 지금 상태로 응답 (#199)
    // 보통은 좋아요 상태지만, 그 사이 같은 사람의 다음 요청이 취소했으면 취소 상태다
    private ContentLikeResponse currentLike(Long id) {
        User user = authenticationFacade.getCurrentUser();
        Content content = contentRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        boolean liked = contentLikeRepository.existsByContentIdAndCreatedById(id, user.getId());
        return contentLikeMapper.toContentLikeResponse(content, liked,
                getContentLikeCount(List.of(id)).getOrDefault(id, 0L));
    }

    /**
     * 게시글 목록 > 좋아요 카운트 조회
     */
    @Transactional(readOnly = true)
    public Map<Long, Long> getContentLikeCount(List<Long> contentIds) {
        return contentLikeRepository.countContentLikeByContentIds(contentIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 게시물 저장 등록/삭제
     */
    public ContentSaveResponse save(Long id) {
        // 로그인 유저 정보 조회
        User user = authenticationFacade.getCurrentUser();

        // 게시물 조회
        Content content = contentRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        // 저장 목록("내가 저장한 글")은 게시글만 조회하므로, 목록에 뜨지 않을 컨텐츠는 저장 자체를 막는다.
        // 밸런스 게임은 마감 후 지나가는 컨텐츠라 저장 대신 '내가 참여한 밸런스 게임'으로 다룬다.
        if (content.getContentType() != ContentType.BOARD) {
            throw new ErrorException(ErrorCode.CONTENT_SAVE_NOT_SUPPORTED);
        }

        // 기존 저장 조회
        ContentSave newSave = null;
        Optional<ContentSave> existSave = contentSaveRepository.findByContentIdAndCreatedBy(id, user);

        if (existSave.isPresent()) {
            // 저장 취소
            contentSaveRepository.delete(existSave.get());
        } else {
            // 저장 등록
            newSave = ContentSave.builder().content(content).build();
            contentSaveRepository.save(newSave);
        }

        // 저장 조회
        // 저장 수 조회
        long saveCount = getContentSaveCount(List.of(content.getId()))
                .getOrDefault(content.getId(), 0L);

        return contentSaveMapper.toContentSaveResponse(content, newSave, saveCount);
    }

    /**
     * 게시글 목록 > 저장 카운트 조회
     */
    @Transactional(readOnly = true)
    public Map<Long, Long> getContentSaveCount(List<Long> contentIds) {
        return contentSaveRepository.countContentSaveByContentIds(contentIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 게시글 - 좋아요id 조회
     */
    @Transactional(readOnly = true)
    public Set<Long> getUserLikedContentIds(Long userId, List<Long> contentIds) {
        return contentLikeRepository.findUserLikedContentIds(userId, contentIds);
    }

    /**
     * 게시글 - 저장id 조회
     */
    @Transactional(readOnly = true)
    public Set<Long> getUserSavedContentIds(Long userId, List<Long> contentIds) {
        return contentSaveRepository.findUserSavedContentIds(userId, contentIds);
    }
}
