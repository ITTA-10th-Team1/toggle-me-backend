# Toggle, Me! Backend

좋아하는 것들을 나만의 방에 모으는 취향 아카이브 서비스 **토글미**의 백엔드 저장소입니다.

## 기술 스택

- Java 21, Spring Boot
- Spring Security (OAuth2 Resource Server, JWT), Spring Data JPA, Flyway
- MySQL (로컬은 Docker Compose)
- springdoc-openapi (Swagger UI)

## 로컬 실행

```bash
cp .env.example .env   # DB, JWT_SECRET, KAKAO_APP_ID 값 채우기
docker compose up -d   # 로컬 MySQL
./gradlew bootRun
./gradlew test         # 로컬 MySQL이 실행 중이어야 한다
```

- API 문서: http://localhost:8080/swagger-ui/index.html
- 관리자 대시보드: http://localhost:8080/admin.html

## 환경 변수

`.env.example`을 복사해 `.env`를 만든다. `.env`는 커밋하지 않는다.

| 이름 | 설명 |
| --- | --- |
| `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, `DB_ROOT_PASSWORD` | 로컬 MySQL 접속 정보 |
| `JWT_SECRET` | Base64 인코딩된 32바이트 이상 키 (`openssl rand -base64 32`) |
| `KAKAO_APP_ID` | 카카오 개발자 콘솔의 앱 ID |
| `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET` | 같은 앱의 REST API 키(책 검색, 웹 카카오 로그인)와 Client Secret(콘솔에서 켰을 때만). 테스트만 돌릴 때는 비워도 된다 |
| `GEMINI_API_KEY` | 이미지 분석용 Google AI Studio API 키. 테스트만 돌릴 때는 아무 값이나 넣어도 된다 |
| `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET` | 냉장고 AI 추천의 음식 사진 검색(NAVER API HUB 검색 API). 테스트만 돌릴 때는 비워도 된다 |
| `S3_BUCKET`, `AWS_REGION` | 이미지 버킷과 리전. 기본값은 개발 버킷 `toggleme-dev-images`, `ap-northeast-2` |
| `ADMIN_DASHBOARD_USERNAME`, `ADMIN_DASHBOARD_PASSWORD` | 관리자 대시보드 HTTP Basic 계정. 둘 중 하나라도 비어 있으면 접근이 거부된다. 둘 다 있으면 Swagger도 이 계정으로만 열린다 |
| `METRICS_SCRAPE_USERNAME`, `METRICS_SCRAPE_PASSWORD` | Grafana Cloud 지표 수집 전용 HTTP Basic 계정. `/actuator/prometheus`만 열린다. 비우면 관리자 계정으로 수집한다 |

S3 자격 증명은 `.env`가 아니라 `~/.aws/credentials`(개발용 IAM 사용자 키)에 둔다. 운영 서버는 EC2 IAM 역할을 쓴다.

## 문서

- AI 개발 도구 지침: [AGENTS.md](AGENTS.md)
- 개발 문서 목차: [docs/README.md](docs/README.md)
