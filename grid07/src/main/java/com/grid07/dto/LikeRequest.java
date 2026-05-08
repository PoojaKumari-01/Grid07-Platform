package com.grid07.dto;

import lombok.Data;

@Data
public class LikeRequest {
    private Long userId;        // the human who is liking
    private String authorType;  // always "USER" for likes
}
