package com.marketplace.compatibility.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidBuildException extends RuntimeException {

    public InvalidBuildException(String message) {
        super(message);
    }
}
