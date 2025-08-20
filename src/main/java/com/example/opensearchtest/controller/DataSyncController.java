package com.example.opensearchtest.controller;

import com.example.opensearchtest.service.DataSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/sync")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class DataSyncController {

    private final DataSyncService dataSyncService;

    @PostMapping("/data")
    public Map<String, Object> syncData() {
        return dataSyncService.syncDataToOpenSearch();
    }

    @DeleteMapping("/index")
    public Map<String, Object> deleteIndex() {
        return dataSyncService.deleteIndex();
    }

    @PostMapping("/reindex")
    public Map<String, Object> reindex() {
        return dataSyncService.reindexAll();
    }
} 