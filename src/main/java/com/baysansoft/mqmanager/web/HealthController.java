package com.baysansoft.mqmanager.web;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class HealthController {

    private final String version;

    HealthController(@Value("${mqmanager.version}") String version) {
        this.version = version;
    }

    @GetMapping("/health")
    Map<String, Object> health() {
        return Map.of("ok", true, "version", version);
    }
}
