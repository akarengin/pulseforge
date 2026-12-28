package com.akarengin.pulseforge.user.controller;

import com.akarengin.pulseforge.user.dto.UserRequest;
import com.akarengin.pulseforge.user.dto.UserResponse;
import com.akarengin.pulseforge.common.entity.User;
import com.akarengin.pulseforge.user.mapper.UserMapper;
import com.akarengin.pulseforge.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserMapper userMapper;

    @PostMapping
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody UserRequest request) {
        User user = userService.createUser(request.email(), request.password());

        return ResponseEntity.status(HttpStatus.CREATED).body(userMapper.toResponse(user));
    }
}
