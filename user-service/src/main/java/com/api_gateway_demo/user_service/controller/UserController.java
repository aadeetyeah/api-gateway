package com.api_gateway_demo.user_service.controller;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users")
public class UserController {

    @GetMapping
    public String getAllUsers() {
        return "Returning all users from User Service";
    }

    @GetMapping("/{id}")
    public String getUser(@PathVariable Long id) {
        return "Returning user with ID: " + id;
    }
}
