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
                
                // 배치 인덱싱
                String url = String.format("%s://%s:%d/%s/_bulk?pipeline=nlp-bge-pipeline", protocol, host, port, indexName);
                
                // Bulk 요청 본문 생성
                StringBuilder bulkBody = new StringBuilder();
                for (IndexResource resource : batch) {
                    // 메타데이터 라인 (URL에 파이프라인 지정됨)
                    bulkBody.append("{\"index\":{\"_id\":\"").append(resource.getResourceSeq()).append("\"}}\n");
                    
                    // 문서 데이터 라인
                    ObjectNode documentData = objectMapper.createObjectNode();
                    documentData.put("resource_seq", resource.getResourceSeq());
                    documentData.put("title", resource.getTitle());
                    documentData.put("description", resource.getDescription());
                    documentData.put("keyword", resource.getKeyword());
                    documentData.put("landing_page", resource.getLandingPage());
                    documentData.put("concept_seq", resource.getConceptSeq());
                    documentData.put("concept_name", resource.getConceptName());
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
        return "SELECT DISTINCT r.resource_seq, r.title, r.description, r.landing_page, " +
               "COALESCE(r.concept_seq, '') as concept_seq, " +
               "COALESCE(r.concept_name, '') as concept_name, " +
               "COALESCE(STRING_AGG(k.keyword, ', '), '') as keyword " +
               "FROM tb_mt_resource r " +
               "LEFT JOIN tb_mt_keyword_map km ON r.resource_seq = km.resource_seq " +
               "LEFT JOIN tb_mt_keyword k ON km.keyword_seq = k.keyword_seq " +
               "GROUP BY r.resource_seq, r.title, r.description, r.landing_page, r.concept_seq, r.concept_name";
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
                "    \"index.knn\": true,\n" +
                "    \"default_pipeline\": \"nlp-bge-pipeline\",\n" +
                "    \"index.refresh_interval\": \"1s\",\n" +
                "    \"index.number_of_replicas\": \"1\",\n" +
                "    \"analysis\": {\n" +
                "      \"analyzer\": {\n" +
                "        \"ko_nori\": {\n" +
                "          \"type\": \"custom\",\n" +
                "          \"tokenizer\": \"nori_tokenizer\",\n" +
                "          \"filter\": [\"lowercase\"]\n" +
                "        }\n" +
                "      }\n" +
                "    }\n" +
                "  },\n" +
                "  \"mappings\": {\n" +
                "    \"properties\": {\n" +
                "      \"combined_embedding\": {\n" +
                "        \"type\": \"knn_vector\",\n" +
                "        \"dimension\": 1024,\n" +
                "        \"method\": {\n" +
                "          \"name\": \"hnsw\",\n" +
                "          \"engine\": \"lucene\",\n" +
                "          \"space_type\": \"cosinesimil\",\n" +
                "          \"parameters\": { \"m\": 16, \"ef_construction\": 128 }\n" +
                "        }\n" +
                "      },\n" +
                "      \"resource_seq\": { \"type\": \"keyword\" },\n" +
                "      \"title\": {\n" +
                "        \"type\": \"text\",\n" +
                "        \"analyzer\": \"ko_nori\",\n" +
                "        \"fields\": { \"raw\": { \"type\": \"keyword\", \"ignore_above\": 256 } }\n" +
                "      },\n" +
                "      \"description\": { \"type\": \"text\", \"analyzer\": \"ko_nori\" },\n" +
                "      \"keyword\": { \"type\": \"text\", \"analyzer\": \"ko_nori\" },\n" +
                "      \"landing_page\": { \"type\": \"keyword\" },\n" +
                "      \"concept_seq\": { \"type\": \"keyword\" },\n" +
                "      \"concept_name\": { \"type\": \"keyword\" }\n" +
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