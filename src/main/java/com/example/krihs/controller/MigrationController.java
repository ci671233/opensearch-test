package com.example.krihs.controller;

import com.example.krihs.service.DataMigrationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/migration")
@RequiredArgsConstructor
public class MigrationController {
    
    private final DataMigrationService migrationService;
    
    /**
     * OpenSearch 마이그레이션 실행
     */
    @PostMapping("/opensearch")
    public ResponseEntity<Map<String, Object>> migrateToOpenSearch() {
        try {
            log.info("마이그레이션 요청을 받았습니다.");
            
            // 마이그레이션 실행
            migrationService.migrateDataToOpenSearch();
            
            Map<String, Object> response = Map.of(
                "success", true,
                "message", "마이그레이션이 성공적으로 완료되었습니다."
            );
            
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            log.error("마이그레이션 실행 중 오류 발생", e);
            
            Map<String, Object> response = Map.of(
                "success", false,
                "message", "마이그레이션 실패: " + e.getMessage()
            );
            
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    /**
     * 마이그레이션 상태 확인
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getMigrationStatus() {
        try {
            Map<String, Object> status = migrationService.getMigrationStatus();
            return ResponseEntity.ok(status);
            
        } catch (Exception e) {
            log.error("마이그레이션 상태 확인 중 오류 발생", e);
            
            Map<String, Object> response = Map.of(
                "error", "상태 확인 실패: " + e.getMessage()
            );
            
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }
    
    /**
     * 헬스체크
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> healthCheck() {
        Map<String, Object> response = Map.of(
            "status", "UP",
            "service", "Data Migration Tool",
            "timestamp", System.currentTimeMillis()
        );
        
        return ResponseEntity.ok(response);
    }
}
