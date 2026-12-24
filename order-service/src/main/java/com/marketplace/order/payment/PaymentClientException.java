package com.marketplace.order.payment;

public class PaymentClientException extends RuntimeException {

    private final int status;

    public PaymentClientException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
