package edu.gtu.sptm.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/** Lets the frontend check that it reaches the backend before auth is in place. */
@RestController
@RequestMapping(ApiPaths.V1)
public class MetaController {

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        return Map.of("service", "sptm-backend", "apiVersion", "v1", "serverTime", Instant.now());
    }
}
