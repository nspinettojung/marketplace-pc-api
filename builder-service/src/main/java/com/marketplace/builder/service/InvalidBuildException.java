package com.marketplace.builder.service;

public class InvalidBuildException extends RuntimeException {

    public InvalidBuildException(String message) {
        super(message);
    }
}
