package com.aulaquest.community.api.dto;

/** El voto: {@code 1} o {@code -1}. Repetir el que ya se dio lo retira. */
public record VoteRequest(Integer value) {
}
