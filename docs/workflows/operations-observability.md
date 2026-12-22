# 운영 관측

## 외부 API 호출량

기존 Grafana Cloud 수집 경로인 `/actuator/prometheus`에서 `external_api_calls_total{provider,api}`를 확인한다. 각 RestClient는 요청을 보내기 직전에 카운터를 올린다. 실패한 호출 시도도 포함된다. `api`에는 고정 API 경로를 사용하며 검색어와 토큰은 태그에 포함하지 않는다.

| provider | api | 기본 일간 한도 |
| --- | --- | --- |
| `kakao` | `/v1/user/access_token_info` | 미확인. [카카오 쿼터](https://developers.kakao.com/docs/ko/getting-started/quota) |
| `kakao` | `/v2/user/me` | 미확인. [카카오 쿼터](https://developers.kakao.com/docs/ko/getting-started/quota) |
| `kakao` | `/oauth/token` | 미확인(웹 카카오 로그인 인가 코드 교환). [카카오 쿼터](https://developers.kakao.com/docs/ko/getting-started/quota) |
| `kakao` | `/v3/search/book` | 책 검색 30,000건, Daum 검색 전체 50,000건. [카카오 쿼터](https://developers.kakao.com/docs/ko/getting-started/quota) |
| `naver` | `/search/v1/image` | 검색 API 전체 25,000건. [NAVER API HUB 이미지 검색](https://api.ncloud-docs.com/docs/naver-api-hub-search-image) |

Grafana Cloud에 호출량 패널을 추가할 때 아래 쿼리로 최근 24시간의 호출 수를 API별로 합산한다. 공급자 쿼터는 앱의 다른 클라이언트 사용량도 합산할 수 있으므로 한도에 가까우면 공급자 콘솔의 사용량을 확인한다.

```promql
sum by (provider, api) (increase(external_api_calls_total[24h]))
```

## 최근 500 오류

`/admin.html`에서 관리자 HTTP Basic 계정으로 로그인한 뒤 "서버 오류" 메뉴를 열면 최근 미처리 서버 오류를 최신순으로 볼 수 있다. 표는 `GET /api/v1/admin/dashboard/recent-errors`의 결과를 사용한다. 앱 인스턴스마다 메모리에 최대 50건을 보관하며 재시작하면 비워진다.

시각, HTTP 메서드, MVC 라우트 패턴, 예외 클래스, 최대 300자의 메시지를 표시한다. 라우트 패턴을 확인할 수 없으면 경로를 비운다. 오류 메시지에 내부 정보가 들어갈 수 있으므로 운영 로그와 같은 수준으로 취급한다.

## RDS 부하와 느린 쿼리 확인

1. RDS 콘솔에서 대상 DB 인스턴스의 모니터링 설정을 열고 Database Insights Standard의 **Enable Performance Insights**를 켠다. 무료 기본 보관 기간은 7일이다. AWS는 Performance Insights 화면을 CloudWatch Database Insights로 이전했다. [Standard 설정](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_DatabaseInsights.TurningOnStandard.html) · [Database Insights 보관 정책](https://docs.aws.amazon.com/AmazonCloudWatch/latest/monitoring/Database-Insights.html)
2. CloudWatch Database Insights에서 해당 인스턴스와 조사할 시간대를 선택한 뒤 **Top SQL**에서 DB 부하에 기여한 쿼리를 확인한다. [RDS DB 부하 모니터링](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_PerfInsights.html)
3. 작은 MySQL 인스턴스는 `performance_schema`가 꺼져 있을 수 있다. 상세 SQL 지표가 부족하면 `SHOW GLOBAL VARIABLES LIKE 'performance_schema';`로 확인한다. 이 설정을 변경하면 DB 재시작이 필요하므로 운영 변경 절차에 맞춰 적용한다. [RDS Performance Schema](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_PerfInsights.EnableMySQL.html)
