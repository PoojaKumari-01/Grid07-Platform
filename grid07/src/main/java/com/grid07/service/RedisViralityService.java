package com.grid07.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Phase 2: Redis Virality Engine & Atomic Locks
 *
 * Thread-safety guarantee:
 *   Redis INCR is a single atomic server-side operation. It reads, increments,
 *   and returns the new value in ONE step — no race window exists.
 *   Under 200 concurrent requests the counter stops at exactly 100 because
 *   the 101st INCR immediately gets rolled back before any DB write occurs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisViralityService {

    private final StringRedisTemplate redisTemplate;

    // ──────────────────────────────────────────────────────────
    // Redis key helpers
    // ──────────────────────────────────────────────────────────
    public static String viralityKey(Long postId)   { return "post:" + postId + ":virality_score"; }
    public static String botCountKey(Long postId)   { return "post:" + postId + ":bot_count"; }
    public static String cooldownKey(Long botId, Long humanId) {
        return "cooldown:bot_" + botId + ":human_" + humanId;
    }

    // ──────────────────────────────────────────────────────────
    // 1. Virality Score
    // ──────────────────────────────────────────────────────────

    /**
     * Increment virality score based on interaction type.
     * BOT_REPLY = +1 | HUMAN_LIKE = +20 | HUMAN_COMMENT = +50
     */
    public void updateViralityScore(Long postId, String interactionType) {
        String key = viralityKey(postId);
        long delta = switch (interactionType) {
            case "BOT_REPLY"     -> 1L;
            case "HUMAN_LIKE"    -> 20L;
            case "HUMAN_COMMENT" -> 50L;
            default -> 0L;
        };
        if (delta > 0) {
            redisTemplate.opsForValue().increment(key, delta);
            log.info("[Virality] post:{} +{} ({})", postId, delta, interactionType);
        }
    }

    public Long getViralityScore(Long postId) {
        String val = redisTemplate.opsForValue().get(viralityKey(postId));
        return val == null ? 0L : Long.parseLong(val);
    }

    // ──────────────────────────────────────────────────────────
    // 2. Horizontal Cap — max 100 bot replies per post (atomic)
    // ──────────────────────────────────────────────────────────

    /**
     * Returns true and increments counter if under cap.
     * Returns false (and rolls back) if cap is hit.
     *
     * THREAD-SAFETY: INCR is atomic in Redis. The check-then-act
     * happens in one operation — no two threads can both see count == 100.
     */
    public boolean tryIncrementBotCount(Long postId) {
        String key = botCountKey(postId);
        Long newCount = redisTemplate.opsForValue().increment(key); // atomic INCR
        if (newCount != null && newCount > 100) {
            redisTemplate.opsForValue().decrement(key);  // rollback immediately
            log.warn("[HorizontalCap] post:{} BLOCKED — already at 100 bot replies", postId);
            return false;
        }
        log.info("[HorizontalCap] post:{} bot_count now {}", postId, newCount);
        return true;
    }

    /** Rollback helper — called when cooldown check fails after bot_count was already incremented */
    public void tryDecrementBotCount(Long postId) {
        redisTemplate.opsForValue().decrement(botCountKey(postId));
    }

    public Long getBotCount(Long postId) {
        String val = redisTemplate.opsForValue().get(botCountKey(postId));
        return val == null ? 0L : Long.parseLong(val);
    }

    // ──────────────────────────────────────────────────────────
    // 3. Cooldown Cap — bot cannot re-interact with same human within 10 min
    // ──────────────────────────────────────────────────────────

    /**
     * Returns true if the interaction is allowed (no cooldown active).
     * Sets a 10-minute TTL key to block future interactions.
     */
    public boolean checkAndSetCooldown(Long botId, Long humanId) {
        String key = cooldownKey(botId, humanId);
        // setIfAbsent = SET key value NX PX ttl  → atomic in Redis
        Boolean wasAbsent = redisTemplate.opsForValue()
                .setIfAbsent(key, "1", Duration.ofMinutes(10));
        if (Boolean.TRUE.equals(wasAbsent)) {
            log.info("[CooldownCap] bot:{} → human:{} cooldown SET (10 min)", botId, humanId);
            return true;
        }
        log.warn("[CooldownCap] bot:{} → human:{} BLOCKED — cooldown active", botId, humanId);
        return false;
    }
}
