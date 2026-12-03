package com.jiujitsu.api.global.config;

import com.jiujitsu.api.domain.admin.entity.Account;
import com.jiujitsu.api.domain.admin.entity.AccountRole;
import com.jiujitsu.api.domain.admin.repository.AccountRepository;
import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.entity.BoardCategory;
import com.jiujitsu.api.domain.community.board.repository.BoardCategoryRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.content.entity.Content;
import com.jiujitsu.api.domain.community.content.entity.ContentType;
import com.jiujitsu.api.domain.community.content.repository.ContentRepository;
import com.jiujitsu.api.domain.competition.entity.Competition;
import com.jiujitsu.api.domain.competition.repository.CompetitionRepository;
import com.jiujitsu.api.domain.setting.service.AppSettingService;
import com.jiujitsu.api.domain.setting.service.BannedWordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Slf4j
@Component
@Profile("local")
@RequiredArgsConstructor
public class LocalDataInitializer implements ApplicationRunner {

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final BannedWordService bannedWordService;
    private final AppSettingService appSettingService;
    private final BoardCategoryRepository boardCategoryRepository;
    private final CompetitionRepository competitionRepository;
    private final ContentRepository contentRepository;
    private final BoardRepository boardRepository;

    private static final List<String> DEFAULT_BANNED_WORDS = List.of(
            "씨발", "씨팔", "시팔", "ㅅㅂ",
            "개새끼",
            "병신", "ㅂㅅ",
            "창녀", "창년",
            "지랄",
            "존나",
            "fuck", "shit", "asshole", "bitch", "cunt"
    );

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        createAdminIfNotExists("admin@test.com", "admin1234", "테스트관리자");
        seedBannedWords();
        seedAppSettings();
        bannedWordService.refreshCache();
        seedLinkedPostTestData();
        log.info("[LocalDataInitializer] 초기화 완료");
        log.info("[LocalDataInitializer] email: admin@test.com / password: admin1234");
    }

    private void createAdminIfNotExists(String email, String password, String name) {
        if (accountRepository.existsByEmail(email)) return;

        accountRepository.save(Account.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .name(name)
                .role(AccountRole.OPERATOR)
                .build());
    }

    private void seedBannedWords() {
        for (String word : DEFAULT_BANNED_WORDS) {
            bannedWordService.seedIfAbsent(word);
        }
        log.info("[LocalDataInitializer] 금칙어 {}개 시드 완료", DEFAULT_BANNED_WORDS.size());
    }

    private void seedLinkedPostTestData() {
        if (competitionRepository.existsBySearchNameAndCompetitionYear("테스트 대회 2026", 2026)) return;

        // 커뮤니티 카테고리 "대회"
        BoardCategory category = boardCategoryRepository.findByName("대회").orElseGet(() ->
                boardCategoryRepository.save(BoardCategory.builder()
                        .name("대회")
                        .description("대회 관련 이야기")
                        .displayOrder(2)
                        .isActive(true)
                        .build()));

        // 대회 1: 연결 글 테스트용
        Competition comp1 = competitionRepository.save(Competition.builder()
                .name("테스트 대회 2026")
                .searchName("테스트 대회 2026")
                .competitionYear(2026)
                .published(true)
                .openDate(LocalDate.of(2026, 12, 20))
                .startTime(LocalTime.of(9, 0))
                .noticeUrl("https://example.com/comp1")
                .build());

        // 대회 2: reassign 대상
        Competition comp2 = competitionRepository.save(Competition.builder()
                .name("다른 대회 2026")
                .searchName("다른 대회 2026")
                .competitionYear(2026)
                .published(true)
                .openDate(LocalDate.of(2026, 12, 21))
                .startTime(LocalTime.of(9, 0))
                .noticeUrl("https://example.com/comp2")
                .build());

        // board1: comp1에 연결, 정상 노출
        Content content1 = contentRepository.save(Content.builder()
                .contentType(ContentType.BOARD)
                .build());
        Board board1 = boardRepository.save(Board.builder()
                .category(category)
                .content(content1)
                .title("테스트 대회 후기 (노출)")
                .body("테스트 대회 후기 본문입니다.")
                .build());
        board1.changeCompetition(comp1);
        boardRepository.save(board1);

        // board2: comp1에 연결, 숨김 처리
        Content content2 = contentRepository.save(Content.builder()
                .contentType(ContentType.BOARD)
                .build());
        Board board2 = boardRepository.save(Board.builder()
                .category(category)
                .content(content2)
                .title("테스트 대회 후기 (숨김)")
                .body("숨김 처리된 본문입니다.")
                .build());
        board2.changeCompetition(comp1);
        board2.hide();
        boardRepository.save(board2);

        // board3: comp2에 연결 — R0019 테스트용 (comp1에 연결되지 않은 게시글)
        Content content3 = contentRepository.save(Content.builder()
                .contentType(ContentType.BOARD)
                .build());
        Board board3 = boardRepository.save(Board.builder()
                .category(category)
                .content(content3)
                .title("다른 대회 게시글 (comp1에 연결 안 됨)")
                .body("다른 대회에 연결된 본문입니다.")
                .build());
        board3.changeCompetition(comp2);
        boardRepository.save(board3);

        log.info("[LocalDataInitializer] 연결 글 테스트 데이터 시드 완료 — comp1.id={}, comp2.id={}, board1={}, board2={}, board3={}",
                comp1.getId(), comp2.getId(), board1.getId(), board2.getId(), board3.getId());
    }

    private void seedAppSettings() {
        appSettingService.seedIfAbsent("notification_send_time", "18:00");
        appSettingService.seedIfAbsent("pre_check_alert_time", "14:00");
        appSettingService.seedIfAbsent("discord_webhook_url", "");
        appSettingService.seedIfAbsent("popular_competition_min_interest", "10");
        appSettingService.seedIfAbsent("competition_story_max_count", "5");
        appSettingService.seedIfAbsent("result_banner_duration_days", "14");
        appSettingService.seedIfAbsent("sanction_warning_threshold", "1");
        appSettingService.seedIfAbsent("sanction_suspension_7d_threshold", "2");
        appSettingService.seedIfAbsent("sanction_suspension_30d_threshold", "3");
        appSettingService.seedIfAbsent("sanction_permanent_ban_threshold", "4");
        log.info("[LocalDataInitializer] 운영 설정값 시드 완료");
    }
}
