package com.jiujitsu.api.global.config;

import com.jiujitsu.api.domain.admin.entity.Account;
import com.jiujitsu.api.domain.admin.entity.AccountRole;
import com.jiujitsu.api.domain.admin.repository.AccountRepository;
import com.jiujitsu.api.domain.setting.service.AppSettingService;
import com.jiujitsu.api.domain.setting.service.BannedWordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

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
    public void run(ApplicationArguments args) {
        createAdminIfNotExists("admin@test.com", "admin1234", "테스트관리자");
        seedBannedWords();
        seedAppSettings();
        bannedWordService.refreshCache();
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
