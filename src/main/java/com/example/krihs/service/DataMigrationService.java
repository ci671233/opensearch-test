package com.example.krihs.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataMigrationService {
    
    private final JdbcTemplate jdbcTemplate;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    
    @Value("${opensearch.host}")
    private String host;
    
    @Value("${opensearch.port}")
    private int port;
    
    @Value("${opensearch.protocol}")
    private String protocol;
    
    @Value("${opensearch.username}")
    private String username;
    
    @Value("${opensearch.password}")
    private String password;
    
    @Value("${opensearch.index-name}")
    private String indexName;
    
    @Value("${opensearch.pipeline-name}")
    private String pipelineName;
    
    /**
     * DB 데이터를 OpenSearch로 마이그레이션
     */
    public boolean migrateDataToOpenSearch() {
        try {
            log.info("마이그레이션을 시작합니다...");
            
            // 1. 기존 DB에서 데이터 조회
            List<Map<String, Object>> dataResources = getAllDataResources();
            log.info("총 {}개의 데이터를 조회했습니다.", dataResources.size());
            
            // 2. OpenSearch에 배치 삽입
            int successCount = 0;
            int failCount = 0;
            
            // 배치 크기
            int batchSize = 100;
            
            for (int i = 0; i < dataResources.size(); i += batchSize) {
                int endIndex = Math.min(i + batchSize, dataResources.size());
                List<Map<String, Object>> batch = dataResources.subList(i, endIndex);
                
                try {
                    insertBatchToOpenSearch(batch);
                    successCount += batch.size();
                    log.info("배치 삽입 성공: {}/{} (성공: {}, 실패: {})", 
                            endIndex, dataResources.size(), successCount, failCount);
                } catch (Exception e) {
                    failCount += batch.size();
                    log.error("배치 삽입 실패: {}/{} - 오류: {}", 
                            endIndex, dataResources.size(), e.getMessage(), e);
                }
            }
            
            log.info("마이그레이션 완료 - 총: {}, 성공: {}, 실패: {}", 
                    dataResources.size(), successCount, failCount);
            
            return failCount == 0;
            
        } catch (Exception e) {
            log.error("마이그레이션 중 오류 발생: {}", e.getMessage(), e);
            return false;
        }
    }
    
    /**
     * DB에서 모든 데이터 리소스 조회
     */
    private List<Map<String, Object>> getAllDataResources() {
        try {
            log.info("데이터베이스에서 리소스를 조회합니다...");
            
            String sql = "SELECT " +
                "dr.id::text as id, " +
                "dr.title, " +
                "dr.description, " +
                "CASE WHEN dr.publisher IS NULL THEN '' ELSE dr.publisher::text END as publisher_name, " +
                "CASE WHEN dr.theme IS NULL THEN '' ELSE dr.theme::text END as category_name, " +
                "dr.type, " +
                "dr.keyword, " +
                "dr.issued, " +
                "dr.modified, " +
                "COALESCE(drcs.data_format, '') as data_format, " +
                "COALESCE(drcs.period_unit, '') as period_unit, " +
                "COALESCE(drcs.period_value, 0) as period_value, " +
                "COALESCE(download_stats.download_count, 0) as download_count, " +
                "COALESCE(like_stats.like_count, 0) as like_count, " +
                "COALESCE(download_stats.total_file_size, 0) as total_file_size, " +
                "COALESCE(dr.view_cnt, 0) as view_count, " +
                "dr.delete_apprv, " +
                "dr.access_rights, " +
                "COALESCE(dr.qualified_attrb::text, '') as qualified_attrb " +
                "FROM idp.dt_resource dr " +
                "LEFT JOIN idp.dt_resource_collect_spec drcs ON dr.id = drcs.resource_id " +
                "LEFT JOIN idp.cm_group ug ON dr.qualified_attrb = ug.id " +
                "LEFT JOIN ( " +
                "    SELECT resource_id, " +
                "           SUM(dn_cnt) as download_count, " +
                "           SUM(byte_size) as total_file_size " +
                "    FROM idp.dt_distribution " +
                "    GROUP BY resource_id " +
                ") download_stats ON dr.id = download_stats.resource_id " +
                "LEFT JOIN ( " +
                "    SELECT resource_id, COUNT(*) as like_count " +
                "    FROM idp.dt_like " +
                "    GROUP BY resource_id " +
                ") like_stats ON dr.id = like_stats.resource_id " +
                "WHERE dr.delete_apprv IS NULL " +
                "  AND dr.access_rights = 'Y' " +
                "ORDER BY dr.issued DESC";
            
            log.info("SQL 쿼리 실행: {}", sql);
            List<Map<String, Object>> result = jdbcTemplate.queryForList(sql);
            log.info("데이터베이스 조회 완료: {}개 레코드", result.size());
            
            // 첫 번째 레코드 샘플 로깅
            if (!result.isEmpty()) {
                log.info("첫 번째 레코드 샘플: {}", result.get(0));
            }
            
            return result;
            
        } catch (Exception e) {
            log.error("데이터베이스 조회 실패: {}", e.getMessage(), e);
            throw e;
        }
    }
    
    /**
     * OpenSearch에 배치 문서 삽입
     */
    private void insertBatchToOpenSearch(List<Map<String, Object>> resources) {
        try {
            log.info("OpenSearch에 배치 문서 삽입 시작 - {}개 문서", resources.size());
            
            // 파이프라인을 사용하여 배치 삽입
            String url = String.format("%s://%s:%d/%s/_bulk?pipeline=%s", 
                    protocol, host, port, indexName, pipelineName);
            log.info("OpenSearch Bulk URL: {}", url);
            
            // Bulk 요청 본문 생성
            StringBuilder bulkBody = new StringBuilder();
            for (Map<String, Object> resource : resources) {
                String resourceId = resource.get("id").toString();
                
                // 메타데이터 라인
                bulkBody.append("{\"index\":{\"_id\":\"").append(resourceId).append("\"}}\n");
                
                // 문서 데이터 라인
                ObjectNode document = convertToOpenSearchDocument(resource);
                bulkBody.append(document.toString()).append("\n");
            }
            
            log.info("Bulk 요청 본문 크기: {} bytes", bulkBody.length());
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBasicAuth(username, password);
            
            HttpEntity<String> entity = new HttpEntity<>(bulkBody.toString(), headers);
            
            log.info("OpenSearch Bulk API 호출 시작...");
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
            log.info("OpenSearch Bulk API 응답 상태: {}", response.getStatusCode());
            
            if (!response.getStatusCode().is2xxSuccessful()) {
                log.error("배치 삽입 실패 - 응답: {}", response.getBody());
                throw new RuntimeException("OpenSearch Bulk API 호출 실패: " + response.getStatusCode());
            }
            
            log.info("배치 삽입 성공 - {}개 문서", resources.size());
            
        } catch (Exception e) {
            log.error("배치 삽입 중 오류 - 오류: {}", e.getMessage(), e);
            throw e;
        }
    }
    
    /**
     * DB 결과를 OpenSearch 문서 형식으로 변환
     */
    private ObjectNode convertToOpenSearchDocument(Map<String, Object> resource) {
        ObjectNode document = objectMapper.createObjectNode();
        
        // 기본 필드
        document.put("id", resource.get("id").toString());
        document.put("title", getStringValue(resource, "title"));
        document.put("description", getStringValue(resource, "description"));
        document.put("publisher_name", getStringValue(resource, "publisher_name"));
        document.put("category_name", getStringValue(resource, "category_name"));
        document.put("type", getStringValue(resource, "type"));
        document.put("keyword", getStringValue(resource, "keyword"));
        
        // 날짜 필드
        if (resource.get("issued") != null) {
            document.put("issued", formatDateTime(resource.get("issued")));
        }
        if (resource.get("modified") != null) {
            document.put("modified", formatDateTime(resource.get("modified")));
        }
        
        // 메타데이터 필드
        document.put("data_format", getStringValue(resource, "data_format"));
        document.put("period_unit", getStringValue(resource, "period_unit"));
        document.put("period_value", getIntegerValue(resource, "period_value"));
        
        // 수치 필드
        document.put("download_count", getLongValue(resource, "download_count"));
        document.put("like_count", getLongValue(resource, "like_count"));
        document.put("total_file_size", getLongValue(resource, "total_file_size"));
        document.put("view_count", getIntegerValue(resource, "view_count"));
        document.put("qualified_attrb", getStringValue(resource, "qualified_attrb"));

        // combined_text는 파이프라인에서 생성됨
        // combined_embedding도 파이프라인에서 생성됨
        
        return document;
    }
    
    /**
     * 문자열 값 안전하게 추출
     */
    private String getStringValue(Map<String, Object> resource, String key) {
        Object value = resource.get(key);
        return value != null ? value.toString() : "";
    }
    
    /**
     * 정수 값 안전하게 추출
     */
    private Integer getIntegerValue(Map<String, Object> resource, String key) {
        Object value = resource.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return 0;
    }
    
    /**
     * Long 값 안전하게 추출
     */
    private Long getLongValue(Map<String, Object> resource, String key) {
        Object value = resource.get(key);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0L;
    }
    
    /**
     * 날짜/시간 형식 변환
     */
    private String formatDateTime(Object dateTime) {
        if (dateTime instanceof LocalDateTime) {
            return ((LocalDateTime) dateTime).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } else if (dateTime instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) dateTime).toLocalDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } else if (dateTime instanceof java.sql.Date) {
            return ((java.sql.Date) dateTime).toLocalDate().atStartOfDay().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
        return dateTime.toString();
    }
    
    /**
     * 마이그레이션 상태 확인
     */
    public Map<String, Object> getMigrationStatus() {
        try {
            // DB 데이터 수 확인
            String dbCountSql = "SELECT COUNT(*) " +
                "FROM idp.dt_resource " +
                "WHERE delete_apprv IS NULL AND access_rights = 'Y'";
            Integer dbCount = jdbcTemplate.queryForObject(dbCountSql, Integer.class);
            
            // OpenSearch 데이터 수 확인
            String url = String.format("%s://%s:%d/%s/_count", protocol, host, port, indexName);
            HttpHeaders headers = new HttpHeaders();
            headers.setBasicAuth(username, password);
            HttpEntity<String> entity = new HttpEntity<>(headers);
            
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);
            JsonNode responseJson = objectMapper.readTree(response.getBody());
            Integer esCount = responseJson.path("count").asInt();
            
            Map<String, Object> status = new HashMap<>();
            status.put("dbCount", dbCount);
            status.put("esCount", esCount);
            status.put("difference", dbCount - esCount);
            status.put("syncRate", dbCount > 0 ? (double) esCount / dbCount * 100 : 0);
            
            return status;
            
        } catch (Exception e) {
            log.error("마이그레이션 상태 확인 중 오류", e);
            Map<String, Object> status = new HashMap<>();
            status.put("error", e.getMessage());
            return status;
        }
    }
}