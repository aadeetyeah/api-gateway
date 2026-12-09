package com.api_gateway_demo.order_service.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/orders")
public class OrderController {

    @GetMapping
    public String getAllOrders() {
        return "Returning all orders from Order Service";
    }

    @GetMapping("/{id}")
    public String getOrder(@PathVariable Long id) {
        return "Returning order with ID: " + id;
    }
}
