package com.grid07;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 4: Race Condition Test
 *
 * Fires 200 concurrent bot comment requests against a single post.
 * Expects exactly 100 to succeed (HTTP 200) and 100 to be rejected (HTTP 429).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ConcurrencyTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void botHorizontalCapStopsAtExactly100() throws InterruptedException {
        String base = "http://localhost:" + port;

        // 1. Create a post owned by a human user
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        String postBody = """
            {"authorId":1,"authorType":"USER","content":"Test post for race condition"}
            """;
        ResponseEntity<Map> postResp = restTemplate.postForEntity(
                base + "/api/posts", new HttpEntity<>(postBody, headers), Map.class);
        assertThat(postResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Extract post id from response
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) postResp.getBody().get("data");
        int postId = (int) data.get("id");

        // 2. Fire 200 concurrent bot comment requests
        int threads = 200;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(1);     // all threads start at same time
        AtomicInteger successes  = new AtomicInteger(0);
        AtomicInteger rejections = new AtomicInteger(0);

        for (int i = 1; i <= threads; i++) {
            final int botId = i;
            pool.submit(() -> {
                try {
                    latch.await();  // wait for green light
                    String body = String.format(
                        "{\"authorId\":%d,\"authorType\":\"BOT\",\"content\":\"bot reply\","
                        + "\"depthLevel\":1,\"targetHumanId\":1}", botId);
                    ResponseEntity<Map> r = restTemplate.postForEntity(
                            base + "/api/posts/" + postId + "/comments",
                            new HttpEntity<>(body, headers), Map.class);
                    if (r.getStatusCode() == HttpStatus.OK) {
                        successes.incrementAndGet();
                    } else {
                        rejections.incrementAndGet();
                    }
                } catch (Exception e) {
                    rejections.incrementAndGet();
                }
            });
        }

        latch.countDown();   // release all 200 threads simultaneously
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        System.out.println("✅ Successes : " + successes.get());
        System.out.println("🚫 Rejections: " + rejections.get());

        // Critical assertion — must stop at EXACTLY 100
        assertThat(successes.get())
                .as("Horizontal cap must stop at exactly 100 bot replies")
                .isEqualTo(100);
        assertThat(rejections.get()).isEqualTo(100);
    }
}
