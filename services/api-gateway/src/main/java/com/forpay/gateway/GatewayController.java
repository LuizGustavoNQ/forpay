package com.forpay.gateway;

import java.io.IOException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;

@RestController
class GatewayController {
    private final GatewayForwarder forwarder;

    GatewayController(GatewayForwarder forwarder) {
        this.forwarder = forwarder;
    }

    @GetMapping({"/", "/index.html"})
    ResponseEntity<byte[]> ui() {
        return forwarder.ui();
    }

    @GetMapping("/keycloak/**")
    ResponseEntity<byte[]> keycloakAdapter(HttpServletRequest request) {
        return forwarder.staticAsset(request);
    }

    @RequestMapping("/api/v1/**")
    ResponseEntity<byte[]> proxy(HttpServletRequest request) throws IOException {
        return forwarder.forward(request, request.getInputStream().readAllBytes());
    }
}
