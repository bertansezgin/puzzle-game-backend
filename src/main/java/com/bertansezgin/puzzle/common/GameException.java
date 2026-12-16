package com.bertansezgin.puzzle.common;

import org.springframework.http.HttpStatus;

/** A rule of the game was broken; carries a stable error code for the client. */
public class GameException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public GameException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static GameException notFound(String what) {
        return new GameException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
    }
}
