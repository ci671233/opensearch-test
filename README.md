# OpenSearch Test Project

Spring Boot를 사용한 OpenSearch 테스트 프로젝트입니다.

## 프로젝트 구조

```
opensearch-test/
├── src/main/java/com/example/opensearchtest/
│   ├── controller/
│   │   ├── DataSyncController.java
│   │   └── SearchController.java
│   ├── entity/
│   │   └── IndexResource.java
│   ├── service/
│   │   ├── DataSyncService.java
│   │   ├── OpenSearchService.java
│   │   └── RestTemplateConfig.java
│   └── OpenSearchTestApplication.java
├── src/main/resources/
│   ├── application.yml
│   └── static/
│       ├── index.html
│       └── js/
│           └── app.js
└── build.gradle.kts
```

## 주요 기능

- OpenSearch와의 데이터 동기화
- 인덱스 관리 (생성, 삭제, 재인덱싱)
- 검색 기능
- 웹 인터페이스

## API 엔드포인트

### 데이터 동기화
- `POST /api/sync/data` - 데이터를 OpenSearch에 동기화
- `DELETE /api/sync/index` - 인덱스 삭제
- `POST /api/sync/reindex` - 전체 재인덱싱

### 검색
- `GET /api/search` - 검색 기능

## 실행 방법

1. OpenSearch 서버가 실행 중인지 확인
2. `application.yml`에서 OpenSearch 연결 설정 확인
3. 프로젝트 실행:
   ```bash
   ./gradlew bootRun
   ```

## 기술 스택

- Spring Boot
- OpenSearch
- Gradle
- HTML/JavaScript (프론트엔드) 