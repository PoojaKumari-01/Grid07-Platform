package com.grid07.controller;

import com.grid07.dto.*;
import com.grid07.entity.*;
import com.grid07.service.PostService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;

    /**
     * POST /api/posts
     * Body: { "authorId": 1, "authorType": "USER", "content": "Hello world!" }
     */
    @PostMapping
    public ResponseEntity<ApiResponse<Post>> createPost(@RequestBody PostRequest request) {
        return postService.createPost(request);
    }

    /**
     * POST /api/posts/{postId}/comments
     * Body: {
     *   "authorId": 5,       ← bot/user id
     *   "authorType": "BOT",
     *   "content": "Nice!",
     *   "depthLevel": 1,
     *   "targetHumanId": 2   ← required for BOT so cooldown can be tracked
     * }
     */
    @PostMapping("/{postId}/comments")
    public ResponseEntity<ApiResponse<Comment>> addComment(
            @PathVariable Long postId,
            @RequestBody CommentRequest request) {
        return postService.addComment(postId, request);
    }

    /**
     * POST /api/posts/{postId}/like
     * Body: { "userId": 2 }
     */
    @PostMapping("/{postId}/like")
    public ResponseEntity<ApiResponse<Long>> likePost(
            @PathVariable Long postId,
            @RequestBody LikeRequest request) {
        return postService.likePost(postId, request);
    }
}
