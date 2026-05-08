package com.grid07.dto;

import lombok.Data;

@Data
public class CommentRequest {
    private Long authorId;
    private String authorType;   // "USER" or "BOT"
    private String content;
    private int depthLevel;
    private Long targetHumanId;  // required when authorType = "BOT" (the post owner's userId)
}
