package com.grid07.dto;

import lombok.Data;

@Data
public class PostRequest {
    private Long authorId;
    private String authorType; // "USER" or "BOT"
    private String content;
}
