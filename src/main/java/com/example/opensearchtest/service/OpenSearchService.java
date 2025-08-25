package com.example.opensearchtest.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OpenSearchService {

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

    // 필요 시 설정으로 분리 가능
    private static final String MODEL_ID = "HTkhxZgBTShWdLNKFJ4o"; // BGE-M3 모델 ID
    private static final int KNN_K = 200;
    private static final int DEFAULT_SIZE = 50;
    private static final int HYBRID_WINDOW_SIZE = 200; // RRF 윈도우
    private static final int RRF_C = 60;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    /** 검색 엔트리 */
    public Map<String, Object> search(String searchText, String searchType) {
        try {
            if ("hybrid".equalsIgnoreCase(searchType)) {
                return hybridSearch(searchText); // 2회 호출 + RRF 병합
            }

            String url = String.format("%s://%s:%d/%s/_search", protocol, host, port, indexName);

            // text 또는 neural(=KNN) 본문 생성
            ObjectNode body = createSearchBody(searchText, searchType);
            attachCommonOptions(body, DEFAULT_SIZE);

            ResponseEntity<String> response = callSearch(url, body);
            if (response.getStatusCode().is2xxSuccessful()) {
                JsonNode responseJson = objectMapper.readTree(response.getBody());
                return parseSearchResponse(responseJson);
            } else {
                log.error("OpenSearch API 호출 실패: {} - {}", response.getStatusCode(), response.getBody());
                return createErrorResponse("검색 중 오류가 발생했습니다.");
            }

        } catch (Exception e) {
            log.error("OpenSearch 검색 중 예외 발생", e);
            return createErrorResponse("검색 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    /**
     * text / vector(KNN) 전용 본문 생성
     * - text   → multi_match
     * - vector → KNN (임베딩은 ML Predict API로 생성하여 vector에 주입)
     */
    private ObjectNode createSearchBody(String searchText, String searchType) {
        ObjectNode root = objectMapper.createObjectNode();

        switch (searchType.toLowerCase()) {
            case "text": {
                ObjectNode mm = objectMapper.createObjectNode();
                mm.put("query", searchText);
                mm.putArray("fields").add("title^2").add("description").add("keyword").add("combined_text");

                ObjectNode query = objectMapper.createObjectNode();
                query.set("multi_match", mm);

                root.set("query", query);
                break;
            }

            case "vector": { // KNN 벡터 검색
                float[] vec = bgeEncodeWithPredict(searchText); // OpenSearch ML Predict API로 임베딩 생성
                ObjectNode knnField = objectMapper.createObjectNode();
                knnField.set("vector", toArrayNode(vec));
                knnField.put("k", KNN_K);

                ObjectNode knn = objectMapper.createObjectNode();
                knn.set("combined_embedding", knnField);

                ObjectNode query = objectMapper.createObjectNode();
                query.set("knn", knn);

                root.set("query", query);
                break;
            }

            default:
                throw new IllegalArgumentException("지원하지 않는 searchType: " + searchType);
        }

        return root;
    }

    /**
     * 하이브리드: 텍스트 + KNN 각 1회 호출 → 클라이언트에서 RRF로 병합
     */
    private Map<String, Object> hybridSearch(String searchText) throws Exception {
        String url = String.format("%s://%s:%d/%s/_search", protocol, host, port, indexName);

        // 1) 텍스트 결과
        ObjectNode textBody = createSearchBody(searchText, "text");
        attachCommonOptions(textBody, HYBRID_WINDOW_SIZE);
        ResponseEntity<String> textResp = callSearch(url, textBody);
        JsonNode textJson = objectMapper.readTree(textResp.getBody());
        ArrayNode textHits = (ArrayNode) textJson.path("hits").path("hits");

        // 2) KNN 결과 (임베딩은 Predict API)
        ObjectNode knnBody = createSearchBody(searchText, "vector");
        attachCommonOptions(knnBody, HYBRID_WINDOW_SIZE);
        ResponseEntity<String> knnResp = callSearch(url, knnBody);
        JsonNode knnJson = objectMapper.readTree(knnResp.getBody());
        ArrayNode knnHits = (ArrayNode) knnJson.path("hits").path("hits");

        // 3) RRF 병합
        ArrayNode fused = rrfMerge(textHits, knnHits, RRF_C, DEFAULT_SIZE);

        Map<String, Object> result = new HashMap<>();
        int totalText = textJson.path("hits").path("total").path("value").asInt(0);
        int totalKnn  = knnJson.path("hits").path("total").path("value").asInt(0);
        result.put("total", Math.max(totalText, totalKnn)); // 근사값
        
        // RRF 병합된 결과에서 최대 스코어 계산
        double maxScore = 0.0;
        if (fused.size() > 0) {
            for (JsonNode hit : fused) {
                if (hit.has("_score") && !hit.get("_score").isNull()) {
                    double score = hit.get("_score").asDouble();
                    if (score > maxScore) {
                        maxScore = score;
                    }
                }
            }
        }
        result.put("maxScore", maxScore > 0.0 ? maxScore : null);
        result.put("hits", fused);
        result.put("success", true);
        return result;
    }

    /** RRF 병합: score = Σ 1/(c + rank) */
    private ArrayNode rrfMerge(ArrayNode a, ArrayNode b, int c, int limit) {
        Map<String, RrfEntry> map = new HashMap<>();

        // A: text
        for (int i = 0; i < a.size(); i++) {
            JsonNode hit = a.get(i);
            String id = hit.path("_id").asText();
            map.computeIfAbsent(id, k -> new RrfEntry(hit)).rankText = i + 1;
        }
        // B: knn
        for (int i = 0; i < b.size(); i++) {
            JsonNode hit = b.get(i);
            String id = hit.path("_id").asText();
            map.computeIfAbsent(id, k -> new RrfEntry(hit)).rankKnn = i + 1;
        }

        for (RrfEntry e : map.values()) {
            double s = 0.0;
            if (e.rankText != null) s += 1.5 / (c + e.rankText);
            if (e.rankKnn  != null) s += 1.0 / (c + e.rankKnn);
            e.fused = s;
        }

        ArrayNode out = objectMapper.createArrayNode();
        map.values().stream()
           .sorted((x, y) -> Double.compare(y.fused, x.fused))
           .limit(limit)
           .forEach(e -> {
               if (e.hit instanceof ObjectNode) {
                   ((ObjectNode) e.hit).put("_score", e.fused);
               }
               out.add(e.hit);
           });
        return out;
    }

    private static class RrfEntry {
        final JsonNode hit;
        Integer rankText;
        Integer rankKnn;
        double fused;
        RrfEntry(JsonNode hit){ this.hit = hit; }
    }

    /** 공통 옵션 부착 */
    private void attachCommonOptions(ObjectNode body, int size) {
        body.put("size", size);
        body.put("track_total_hits", true);

        ArrayNode source = objectMapper.createArrayNode();
        source.add("id").add("title").add("description").add("publisher_name").add("category_name").add("type").add("keyword").add("issued").add("modified").add("data_format").add("period_unit").add("period_value").add("download_count").add("like_count").add("total_file_size").add("view_count").add("combined_text");
        body.set("_source", source);
    }

    /** 실제 HTTP 호출 */
    private ResponseEntity<String> callSearch(String url, ObjectNode body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(username, password);
        HttpEntity<String> entity = new HttpEntity<>(body.toString(), headers);
        return restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
    }

    // -------------------------
    // 임베딩: OpenSearch ML Predict API
    // -------------------------
    private float[] bgeEncodeWithPredict(String text) {
        try {
            String url = String.format(
                "%s://%s:%d/_plugins/_ml/_predict/text_embedding/%s",
                protocol, host, port, MODEL_ID
            );

            ObjectNode req = objectMapper.createObjectNode();
            req.putArray("text_docs").add(text);
            req.put("return_number", true);
            req.putArray("target_response").add("sentence_embedding");

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBasicAuth(username, password);
            HttpEntity<String> entity = new HttpEntity<>(req.toString(), headers);

            ResponseEntity<String> resp = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
            if (!resp.getStatusCode().is2xxSuccessful()) {
                throw new IllegalStateException("Predict API 실패: " + resp.getStatusCode() + " - " + resp.getBody());
            }

            JsonNode root = objectMapper.readTree(resp.getBody());
            float[] vec = extractEmbedding(root);
            if (vec == null || vec.length == 0) {
                throw new IllegalStateException("임베딩 파싱 실패: " + resp.getBody());
            }
            return vec;

        } catch (Exception e) {
            log.error("BGE-M3 임베딩 생성 실패", e);
            throw new RuntimeException("임베딩 생성 실패", e);
        }
    }

    /**
     * 다양한 ML 응답 포맷을 처리:
     * 주로 inference_results[0].output[0].data 에 포함
     */
    private float[] extractEmbedding(JsonNode root) {
        JsonNode results = root.path("inference_results");
        if (results.isArray() && results.size() > 0) {
            JsonNode output = results.get(0).path("output");
            if (output.isArray() && output.size() > 0) {
                JsonNode first = output.get(0);
                float[] v = readFloatArray(first.path("data"));       // 선호 경로
                if (v != null) return v;
                v = readFloatArray(first.path("embedding"));           // 대안 키
                if (v != null) return v;
            } else {
                // object 형식일 때
                float[] v = readFloatArray(output.path("embedding"));
                if (v != null) return v;
            }
        }
        // 최상위에 embedding이 오는 변형 케이스
        return readFloatArray(root.path("embedding"));
    }

    private float[] readFloatArray(JsonNode node) {
        if (node == null || node.isMissingNode() || !node.isArray()) return null;
        float[] v = new float[node.size()];
        for (int i = 0; i < node.size(); i++) {
            v[i] = (float) node.get(i).asDouble();
        }
        return v;
    }

    private ArrayNode toArrayNode(float[] vec) {
        ArrayNode arr = objectMapper.createArrayNode();
        for (float f : vec) arr.add(f);
        return arr;
    }

    /** 공통 파싱 */
    private Map<String, Object> parseSearchResponse(JsonNode responseJson) {
        Map<String, Object> result = new HashMap<>();
        try {
            JsonNode hits = responseJson.path("hits");
            JsonNode total = hits.path("total");
            JsonNode hitsArray = hits.path("hits");

            int totalValue = total.has("value") ? total.get("value").asInt() : 0;
            Double maxScore = null;
            if (!hits.path("max_score").isMissingNode() && !hits.get("max_score").isNull()) {
                maxScore = hits.get("max_score").asDouble();
            }

            result.put("total", totalValue);
            result.put("maxScore", maxScore);
            result.put("hits", hitsArray);
            result.put("success", true);

        } catch (Exception e) {
            log.error("검색 결과 파싱 중 오류", e);
            result.put("success", false);
            result.put("error", "검색 결과를 파싱하는 중 오류가 발생했습니다.");
        }
        return result;
    }

    private Map<String, Object> createErrorResponse(String message) {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("success", false);
        errorResponse.put("error", message);
        return errorResponse;
    }
}
