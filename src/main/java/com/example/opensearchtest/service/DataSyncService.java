package com.example.opensearchtest.service;

import com.example.opensearchtest.entity.IndexResource;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.persistence.EntityManager;
import javax.persistence.Query;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DataSyncService {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final EntityManager entityManager;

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

    public Map<String, Object> syncDataToOpenSearch() {
        try {
            // 1. 인덱스가 없으면 생성
            if (!indexExists()) {
                createIndexWithMapping();
            }
            
            // 2. 조인된 뷰에서 데이터 가져오기
            log.info("PostgreSQL에서 데이터를 가져오는 중...");
            List<IndexResource> resources = loadResourcesWithKeywords();

            if (resources.isEmpty()) {
                Map<String, Object> result = new HashMap<>();
                result.put("success", false);
                result.put("error", "동기화할 데이터가 없습니다.");
                return result;
            }

            log.info("총 {}개의 문서를 인덱싱합니다.", resources.size());

            int successCount = 0;
            int errorCount = 0;
            int batchSize = 500; // 배치 크기
            int totalBatches = (int) Math.ceil((double) resources.size() / batchSize);

            // 배치 단위로 처리
            for (int i = 0; i < resources.size(); i += batchSize) {
                int endIndex = Math.min(i + batchSize, resources.size());
                List<IndexResource> batch = resources.subList(i, endIndex);
                int currentBatch = (i / batchSize) + 1;
                
                log.info("배치 {}/{} 처리 중... (문서 {}~{})", currentBatch, totalBatches, i + 1, endIndex);
                
                // 배치 인덱싱 (파이프라인 사용)
                String url = String.format("%s://%s:%d/%s/_bulk?pipeline=data-resource-pipeline", protocol, host, port, indexName);
                
                // Bulk 요청 본문 생성
                StringBuilder bulkBody = new StringBuilder();
                for (IndexResource resource : batch) {
                    // 메타데이터 라인
                    bulkBody.append("{\"index\":{\"_id\":\"").append(resource.getId()).append("\"}}\n");
                    
                    // 문서 데이터 라인
                    ObjectNode documentData = objectMapper.createObjectNode();
                    documentData.put("id", resource.getId());
                    documentData.put("title", resource.getTitle());
                    documentData.put("description", resource.getDescription());
                    documentData.put("publisher_name", resource.getPublisherName());
                    documentData.put("category_name", resource.getCategoryName());
                    documentData.put("type", resource.getType());
                    documentData.put("keyword", resource.getKeyword());
                    
                    // 날짜 필드
                    if (resource.getIssued() != null) {
                        documentData.put("issued", resource.getIssued().toString());
                    }
                    if (resource.getModified() != null) {
                        documentData.put("modified", resource.getModified().toString());
                    }
                    
                    documentData.put("data_format", resource.getDataFormat());
                    documentData.put("period_unit", resource.getPeriodUnit());
                    documentData.put("period_value", resource.getPeriodValue());
                    documentData.put("download_count", resource.getDownloadCount());
                    documentData.put("like_count", resource.getLikeCount());
                    documentData.put("total_file_size", resource.getTotalFileSize());
                    documentData.put("view_count", resource.getViewCount());
                    // combined_text와 combined_embedding은 파이프라인에서 생성됨
                    
                    bulkBody.append(documentData.toString()).append("\n");
                }

                try {
                    // HTTP 헤더 설정
                    HttpHeaders headers = new HttpHeaders();
                    headers.setContentType(MediaType.APPLICATION_JSON);
                    headers.setBasicAuth(username, password);

                    HttpEntity<String> entity = new HttpEntity<>(bulkBody.toString(), headers);

                    // 배치 인덱싱
                    ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);

                    if (response.getStatusCode() == HttpStatus.OK) {
                        successCount += batch.size();
                        log.info("배치 {}/{} 성공: {}개 문서", currentBatch, totalBatches, batch.size());
                    } else {
                        errorCount += batch.size();
                        log.error("배치 {}/{} 실패: Status {}", currentBatch, totalBatches, response.getStatusCode());
                    }

                } catch (Exception e) {
                    errorCount += batch.size();
                    log.error("배치 {}/{} 처리 중 예외 발생", currentBatch, totalBatches, e);
                }
            }

            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("totalDocuments", resources.size());
            result.put("successCount", successCount);
            result.put("errorCount", errorCount);
            result.put("message", String.format("동기화 완료: 총 %d개 중 %d개 성공, %d개 실패", resources.size(), successCount, errorCount));

            log.info("동기화 완료: 총 {}개 중 {}개 성공, {}개 실패", resources.size(), successCount, errorCount);
            return result;

        } catch (Exception e) {
            log.error("데이터 동기화 중 예외 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "데이터 동기화 중 오류가 발생했습니다: " + e.getMessage());
            return errorResponse;
        }
    }

    public Map<String, Object> deleteIndex() {
        try {
            String url = String.format("%s://%s:%d/%s", protocol, host, port, indexName);
            
            // HTTP 헤더 설정
            HttpHeaders headers = new HttpHeaders();
            headers.setBasicAuth(username, password);

            HttpEntity<String> entity = new HttpEntity<>(headers);

            // 인덱스 삭제
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.DELETE, entity, String.class);
            
            Map<String, Object> result = new HashMap<>();
            if (response.getStatusCode() == HttpStatus.OK) {
                result.put("success", true);
                result.put("message", "인덱스가 성공적으로 삭제되었습니다.");
                log.info("OpenSearch 인덱스 삭제 성공: {}", indexName);
            } else {
                result.put("success", false);
                result.put("error", "인덱스 삭제에 실패했습니다.");
                log.error("OpenSearch 인덱스 삭제 실패: {}", response.getStatusCode());
            }
            
            return result;

        } catch (org.springframework.web.client.HttpClientErrorException.NotFound e) {
            // 인덱스가 이미 없는 경우는 성공으로 처리
            log.info("인덱스가 이미 존재하지 않음: {}", indexName);
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("message", "인덱스가 이미 존재하지 않습니다.");
            return result;
        } catch (Exception e) {
            log.error("인덱스 삭제 중 예외 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "인덱스 삭제 중 오류가 발생했습니다: " + e.getMessage());
            return errorResponse;
        }
    }

    public Map<String, Object> reindexAll() {
        try {
            // 1. 인덱스 삭제
            Map<String, Object> deleteResult = deleteIndex();
            if (!(Boolean) deleteResult.get("success")) {
                return deleteResult;
            }

            // 2. 인덱스 재생성 (올바른 매핑으로)
            createIndexWithMapping();
            log.info("인덱스 재생성 대기 중...");
            Thread.sleep(2000); // 2초 대기

            // 3. 데이터 재동기화
            return syncDataToOpenSearch();

        } catch (Exception e) {
            log.error("전체 재인덱싱 중 예외 발생", e);
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "전체 재인덱싱 중 오류가 발생했습니다: " + e.getMessage());
            return errorResponse;
        }
    }

    private List<IndexResource> loadResourcesWithKeywords() {
        String sql = buildResourceWithKeywordsQuery();
        Query query = entityManager.createNativeQuery(sql, "IndexResourceMapping");
        return query.getResultList();
    }
    
    private String buildResourceWithKeywordsQuery() {
        return "SELECT DISTINCT " +
               "CAST(r.resource_seq AS VARCHAR) as id, " +
               "r.title, " +
               "r.description, " +
               "COALESCE(r.publisher_name, '') as publisher_name, " +
               "COALESCE(r.category_name, '') as category_name, " +
               "COALESCE(r.type, '') as type, " +
               "COALESCE(STRING_AGG(k.keyword, ', '), '') as keyword, " +
               "r.issued, " +
               "r.modified, " +
               "COALESCE(r.data_format, '') as data_format, " +
               "COALESCE(r.period_unit, '') as period_unit, " +
               "COALESCE(r.period_value, 0) as period_value, " +
               "COALESCE(r.download_count, 0) as download_count, " +
               "COALESCE(r.like_count, 0) as like_count, " +
               "COALESCE(r.total_file_size, 0) as total_file_size, " +
               "COALESCE(r.view_count, 0) as view_count " +
               "FROM tb_mt_resource r " +
               "LEFT JOIN tb_mt_keyword_map km ON r.resource_seq = km.resource_seq " +
               "LEFT JOIN tb_mt_keyword k ON km.keyword_seq = k.keyword_seq " +
               "GROUP BY r.resource_seq, r.title, r.description, r.publisher_name, r.category_name, r.type, " +
               "r.issued, r.modified, r.data_format, r.period_unit, r.period_value, r.download_count, r.like_count, r.total_file_size, r.view_count";
    }

    private boolean indexExists() {
        try {
            String url = String.format("%s://%s:%d/%s", protocol, host, port, indexName);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setBasicAuth(username, password);
            HttpEntity<String> entity = new HttpEntity<>(headers);
            
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.HEAD, entity, String.class);
            return response.getStatusCode() == HttpStatus.OK;
        } catch (Exception e) {
            return false;
        }
    }

    private void createIndexWithMapping() {
        try {
            String url = String.format("%s://%s:%d/%s", protocol, host, port, indexName);
    
            String mappingJson =
                "{\n" +
                "  \"settings\": {\n" +
                "    \"index\": {\n" +
                "      \"knn\": true,\n" +
                "      \"knn.algo_param.ef_search\": 100,\n" +
                "      \"number_of_shards\": 1,\n" +
                "      \"number_of_replicas\": 1\n" +
                "    }\n" +
                "  },\n" +
                "  \"mappings\": {\n" +
                "    \"properties\": {\n" +
                "      \"id\": {\"type\": \"keyword\"},\n" +
                "      \"title\": {\"type\": \"text\", \"analyzer\": \"standard\"},\n" +
                "      \"description\": {\"type\": \"text\", \"analyzer\": \"standard\"},\n" +
                "      \"publisher_name\": {\"type\": \"keyword\"},\n" +
                "      \"category_name\": {\"type\": \"keyword\"},\n" +
                "      \"type\": {\"type\": \"keyword\"},\n" +
                "      \"keyword\": {\"type\": \"text\", \"analyzer\": \"standard\"},\n" +
                "      \"issued\": {\"type\": \"date\"},\n" +
                "      \"modified\": {\"type\": \"date\"},\n" +
                "      \"data_format\": {\"type\": \"keyword\"},\n" +
                "      \"period_unit\": {\"type\": \"keyword\"},\n" +
                "      \"period_value\": {\"type\": \"integer\"},\n" +
                "      \"download_count\": {\"type\": \"long\"},\n" +
                "      \"like_count\": {\"type\": \"long\"},\n" +
                "      \"total_file_size\": {\"type\": \"long\"},\n" +
                "      \"view_count\": {\"type\": \"integer\"},\n" +
                "      \"combined_text\": {\"type\": \"text\"},\n" +
                "      \"combined_embedding\": {\n" +
                "        \"type\": \"knn_vector\",\n" +
                "        \"dimension\": 1024,\n" +
                "        \"method\": {\n" +
                "          \"name\": \"hnsw\",\n" +
                "          \"space_type\": \"cosinesimil\",\n" +
                "          \"engine\": \"lucene\"\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  }\n" +
                "}";
    
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBasicAuth(username, password);
            HttpEntity<String> entity = new HttpEntity<>(mappingJson, headers);
    
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.PUT, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("OpenSearch 인덱스 생성 성공: {}", indexName);
            } else {
                log.error("OpenSearch 인덱스 생성 실패: {} - {}", response.getStatusCode(), response.getBody());
            }
        } catch (Exception e) {
            log.error("인덱스 생성 중 예외 발생", e);
        }
    }
}