package com.grid07.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Phase 3: Notification Engine with Smart Batching
 *
 * - First bot interaction in 15 min  → immediate console push + set cooldown
 * - Subsequent interactions in 15 min → queued in Redis List (pending_notifs)
 * - CRON every 5 min                 → drain lists and log summarised messages
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final StringRedisTemplate redisTemplate;

    // Redis key helpers
    private static String notifCooldownKey(Long userId) {
        return "notif_cooldown:user_" + userId;
    }
    private static String pendingNotifsKey(Long userId) {
        return "user:" + userId + ":pending_notifs";
    }

    // ──────────────────────────────────────────────────────────
    // 1. Handle bot interaction → throttle / queue
    // ──────────────────────────────────────────────────────────

    public void handleBotInteraction(Long humanId, Long botId) {
        if (humanId == null) return;

        String cooldownKey = notifCooldownKey(humanId);
        String pendingKey  = pendingNotifsKey(humanId);
        String message     = "Bot " + botId + " replied to your post";

        // SET NX with 15-min TTL — atomic check-and-set
        Boolean wasAbsent = redisTemplate.opsForValue()
                .setIfAbsent(cooldownKey, "1", Duration.ofMinutes(15));

        if (Boolean.TRUE.equals(wasAbsent)) {
            // No cooldown was active → send immediately and set cooldown
            log.info("[Notification] Push Notification Sent to User {}: {}", humanId, message);
        } else {
            // Cooldown active → buffer the notification
            redisTemplate.opsForList().rightPush(pendingKey, message);
            log.info("[Notification] Queued for user {}: {}", humanId, message);
        }
    }

    // ──────────────────────────────────────────────────────────
    // 2. CRON Sweeper — runs every 5 minutes
    // ──────────────────────────────────────────────────────────

    @Scheduled(fixedRate = 300_000)   // 5 minutes = 300,000 ms
    public void sweepPendingNotifications() {
        log.info("[CRON] Sweeping pending notifications...");

        Set<String> keys = redisTemplate.keys("user:*:pending_notifs");
        if (keys == null || keys.isEmpty()) {
            log.info("[CRON] No pending notifications found.");
            return;
        }

        for (String key : keys) {
            List<String> messages = redisTemplate.opsForList().range(key, 0, -1);
            if (messages == null || messages.isEmpty()) continue;

            long count = messages.size();
            String first = messages.get(0);  // e.g. "Bot 3 replied to your post"

            // Parse bot name from first message for the summary
            String summary = count == 1
                ? first
                : first + " and [" + (count - 1) + "] others interacted with your posts.";

            log.info("[Notification] Summarized Push Notification: {}", summary);
            redisTemplate.delete(key);  // clear the list after sending
        }
    }
}
