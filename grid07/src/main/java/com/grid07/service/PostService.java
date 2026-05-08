package com.grid07.service;

import com.grid07.dto.*;
import com.grid07.entity.*;
import com.grid07.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PostService {

    private final PostRepository       postRepository;
    private final CommentRepository    commentRepository;
    private final UserRepository       userRepository;
    private final RedisViralityService viralityService;
    private final NotificationService  notificationService;

    // ──────────────────────────────────────────────────────────
    // POST /api/posts  — create a post
    // ──────────────────────────────────────────────────────────
    @Transactional
    public ResponseEntity<ApiResponse<Post>> createPost(PostRequest request) {
        if (request.getContent() == null || request.getContent().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Content cannot be empty"));
        }

        Post post = Post.builder()
                .authorId(request.getAuthorId())
                .authorType(request.getAuthorType() == null ? "USER" : request.getAuthorType().toUpperCase())
                .content(request.getContent())
                .build();

        Post saved = postRepository.save(post);
        log.info("[Post] Created post id={} by {}:{}", saved.getId(), saved.getAuthorType(), saved.getAuthorId());
        return ResponseEntity.ok(ApiResponse.ok("Post created successfully", saved));
    }

    // ──────────────────────────────────────────────────────────
    // POST /api/posts/{postId}/comments  — add a comment
    // ──────────────────────────────────────────────────────────
    @Transactional
    public ResponseEntity<ApiResponse<Comment>> addComment(Long postId, CommentRequest request) {

        // Validate post exists
        if (!postRepository.existsById(postId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Post not found: " + postId));
        }

        String authorType = request.getAuthorType() == null ? "USER" : request.getAuthorType().toUpperCase();

        // ── GUARDRAIL: Vertical Cap ────────────────────────────
        if (request.getDepthLevel() > 20) {
            log.warn("[VerticalCap] Rejected comment — depth {} > 20", request.getDepthLevel());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(ApiResponse.error("Vertical cap exceeded: comment thread depth cannot exceed 20"));
        }

        if ("BOT".equals(authorType)) {
            // ── GUARDRAIL: Horizontal Cap ──────────────────────
            boolean allowed = viralityService.tryIncrementBotCount(postId);
            if (!allowed) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .body(ApiResponse.error("Horizontal cap exceeded: post already has 100 bot replies"));
            }

            // ── GUARDRAIL: Cooldown Cap ────────────────────────
            if (request.getTargetHumanId() != null) {
                boolean cooldownOk = viralityService.checkAndSetCooldown(
                        request.getAuthorId(), request.getTargetHumanId());
                if (!cooldownOk) {
                    // Roll back the bot_count we just incremented
                    viralityService.tryDecrementBotCount(postId);
                    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                            .body(ApiResponse.error(
                                    "Cooldown cap: bot cannot interact with this user again for 10 minutes"));
                }
            }

            // Update virality
            viralityService.updateViralityScore(postId, "BOT_REPLY");

            // Trigger notification engine
            notificationService.handleBotInteraction(request.getTargetHumanId(), request.getAuthorId());

        } else {
            // Human comment → update virality
            viralityService.updateViralityScore(postId, "HUMAN_COMMENT");
        }

        // All guardrails passed — persist to DB
        Comment comment = Comment.builder()
                .postId(postId)
                .authorId(request.getAuthorId())
                .authorType(authorType)
                .content(request.getContent())
                .depthLevel(request.getDepthLevel())
                .build();

        Comment saved = commentRepository.save(comment);
        log.info("[Comment] Saved comment id={} on post={} depth={}", saved.getId(), postId, saved.getDepthLevel());
        return ResponseEntity.ok(ApiResponse.ok("Comment added successfully", saved));
    }

    // ──────────────────────────────────────────────────────────
    // POST /api/posts/{postId}/like  — like a post
    // ──────────────────────────────────────────────────────────
    public ResponseEntity<ApiResponse<Long>> likePost(Long postId, LikeRequest request) {
        if (!postRepository.existsById(postId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("Post not found: " + postId));
        }

        // Human like → update virality score (+20)
        viralityService.updateViralityScore(postId, "HUMAN_LIKE");
        Long newScore = viralityService.getViralityScore(postId);

        log.info("[Like] User {} liked post {} — new virality score: {}", request.getUserId(), postId, newScore);
        return ResponseEntity.ok(ApiResponse.ok("Post liked! Virality score: " + newScore, newScore));
    }
}
