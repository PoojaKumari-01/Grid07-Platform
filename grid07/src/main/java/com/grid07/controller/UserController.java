package com.grid07.controller;

import com.grid07.dto.ApiResponse;
import com.grid07.entity.Bot;
import com.grid07.entity.User;
import com.grid07.repository.BotRepository;
import com.grid07.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;
    private final BotRepository  botRepository;

    // ── Users ──────────────────────────────────────────────────

    @PostMapping("/users")
    public ResponseEntity<ApiResponse<User>> createUser(@RequestBody User user) {
        return ResponseEntity.ok(ApiResponse.ok("User created", userRepository.save(user)));
    }

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<List<User>>> getUsers() {
        return ResponseEntity.ok(ApiResponse.ok("OK", userRepository.findAll()));
    }

    // ── Bots ───────────────────────────────────────────────────

    @PostMapping("/bots")
    public ResponseEntity<ApiResponse<Bot>> createBot(@RequestBody Bot bot) {
        return ResponseEntity.ok(ApiResponse.ok("Bot created", botRepository.save(bot)));
    }

    @GetMapping("/bots")
    public ResponseEntity<ApiResponse<List<Bot>>> getBots() {
        return ResponseEntity.ok(ApiResponse.ok("OK", botRepository.findAll()));
    }
}
