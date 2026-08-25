package org.example.session11_exercise01.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class HomeController {

    @GetMapping("/")
    public Map<String, Object> home() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service", "rikkeipay-assistant");
        body.put("exercise", "Session 11 - Exercise 01: Langfuse Tracing Infrastructure");
        return body;
    }
}
