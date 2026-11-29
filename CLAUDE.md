# Jiu-Jitsu Lab API

## 스택
- Java 17 / Spring Boot 3.3.4
- Spring Security + JWT (access/refresh/temporary token)
- Spring Data JPA + PostgreSQL (prod) / H2 (test)
- Lombok, OpenFeign, WebFlux(WebClient)
- Firebase FCM, Apple/Kakao/Google OAuth
- Swagger: http://localhost:8080/swagger-ui.html

## 프로젝트 구조
```
src/main/java/com/jiujitsu/api/
  domain/          # 도메인별 패키지 (controller / service / repository / entity / dto / mapper)
    user/
    competition/
    community/     # board / comment / content / profile / balance_game / report
    notice/
    announcement/
    admin/
    dashboard/
    statistics/
    setting/
    file/
    log/
    boot_strap/
  global/          # 공통
    config/
    security/      # JWT, annotation
    exception/
    fcm/
    log/
    util/
    entity/        # BaseEntity 등
    properties/
    profanity/
```

## API 경로
- 베이스: `/api` (spring.mvc.servlet.path)
- 포트: 8080
- API 문서: `GET /api/api-docs`

## 주요 컨벤션
- 도메인 패키지 단위로 controller / service / repository / entity / dto 분리
- 공통 엔티티는 `global/entity`
- 예외는 `global/exception`에서 처리
- 이벤트 기반 처리: `event` 패키지 (competition, notice, file, fcm 등)
- Mapper 패턴 사용 (MapStruct 또는 수동)

## 빌드/실행
```bash
./gradlew bootRun
./gradlew test
./gradlew build
```

## 환경변수 (로컬 실행 시 필요)
- APPLE_TEAM_ID, APPLE_CLIENT_ID
- KAKAO_ADMIN_KEY
- IMAGEKIT_PRIVATE_KEY
- DB 설정은 application-local.yml 또는 application-dev.yml 확인

## 로컬 테스트 환경
- DB: H2 인메모리 (서버 재시작 시 초기화)
- Security: 비활성화 (`local` 프로필)
- 서버 시작 시 테스트 어드민 계정 자동 생성 (`LocalDataInitializer`)
  - email: `admin@test.com` / password: `admin1234`
- H2 콘솔: http://localhost:8080/h2-console (JDBC URL: `jdbc:h2:mem:testdb`)

## 테스트 시나리오 (Swagger 기준)
서버 실행: `./gradlew bootRun -Pspring.profiles.active=local`
Swagger: http://localhost:8080/swagger-ui.html

### 1. 인증 토큰 발급
```
POST /api/admin/auth/login
{ "email": "admin@test.com", "password": "admin1234" }
→ accessToken 복사 → Swagger 우측 상단 Authorize에 Bearer <token> 입력
```

### 2. 테스트 순서 원칙
1. 로그인 → accessToken 발급
2. 수정/추가한 API 호출 (정상 케이스)
3. 엣지 케이스 (필수값 누락, 잘못된 ID, 중복 등)
4. 연관 API 호출해서 사이드이펙트 확인

## 테스트 규칙
작업 완료 후 커밋 전에 반드시 아래 순서로 테스트한다.

1. `./gradlew bootRun`으로 서버 실행
2. Swagger(`http://localhost:8080/swagger-ui.html`)에서 기능 테스트
   - 수정/추가한 API: 정상 케이스 + 엣지 케이스(빈 값, 잘못된 입력 등) 직접 호출
   - 연관된 API(같은 도메인, 의존 관계 있는 엔드포인트)도 함께 호출해서 사이드 이펙트 확인
3. 테스트한 엔드포인트 목록과 각 결과(요청/응답)를 사용자에게 보고한다.
4. 테스트 실패 시 커밋하지 않고 문제를 먼저 해결한다.
5. 테스트 완료 후 반드시 서버를 종료한다: `lsof -ti:8080 | xargs kill -9`

## 필수 확인 규칙
- 커밋 전: 테스트 완료 후 변경 내용을 사용자에게 보고하고 승인을 받는다.
- PR 전: PR 내용을 사용자에게 보고하고 승인을 받는다.
- PR base 브랜치: `develop`으로 올린다. (`dev-temp`는 삭제됨, 2026-11-29 기준)
- 승인 없이 커밋/PR을 진행하지 않는다.
- 단, GitHub 이슈 기반 작업은 예외로 승인 없이 PR을 올린다.
- PR 올릴 때: dev DB(PostgreSQL)에 반영이 필요한 DDL/DML이 있으면 PR 본문에 반드시 명시한다. (없으면 "DB 변경 없음" 명시)

## 작업 규칙
API 작업 완료 후:
1. 변경/추가된 내용(엔드포인트, 요청/응답 스펙, 인증 방식 등)을
   `/Users/gimsehyeon/workspace/jiujitsu/bo/jiu-jitsu-frontend-admin/docs/api-changes.md`에 반드시 기록한다.
   파일이 없으면 새로 생성한다.
2. 작업 내용을 `docs/update/` 폴더에 문서로 정리한다.
   - 파일명: `YYYY-MM-DD-<작업명>.md` (예: `2024-01-15-competition-api.md`)
   - 내용: 작업 배경, 변경 내용, 주요 코드 설명을 내가 이해할 수 있는 수준으로 작성한다.

## 개선 제안 문서
작업 중 사용자 관점에서 기능 확장/개선이 필요하다고 판단되는 내용이 있으면
`docs/suggestions.md`에 아래 형식으로 추가한다.

```
## [기능명]
- 현재: 현재 동작 방식
- 제안: 개선/확장 아이디어
- 이유: 사용자 입장에서 왜 더 나은지
```

## 참고 문서
@docs/admin_feature_api.md
@docs/admin_notion.md
@docs/schedule-to-1220.md
