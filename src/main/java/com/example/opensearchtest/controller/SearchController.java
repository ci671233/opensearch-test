package com.example.opensearchtest.controller;

import com.example.opensearchtest.service.OpenSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/search")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class SearchController {

    private final OpenSearchService openSearchService;

    @PostMapping("/data")
    public Map<String, Object> searchData(@RequestBody Map<String, Object> searchRequest) {
        String searchText = (String) searchRequest.get("searchWord");
        String searchType = (String) searchRequest.get("searchType");
        
        if (searchText == null || searchText.trim().isEmpty()) {
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "검색어를 입력해주세요.");
            return errorResponse;
        }
        
        // 기본값은 하이브리드 검색
        if (searchType == null || searchType.trim().isEmpty()) {
            searchType = "hybrid";
        }
        
        return openSearchService.search(searchText.trim(), searchType.trim());
    }

    // 테스트 엔드포인트 제거됨
} 