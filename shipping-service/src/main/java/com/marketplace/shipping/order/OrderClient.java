package com.marketplace.shipping.order;

public interface OrderClient {

    SubOrderSnapshot subOrder(String subOrderId);

    void updateStatus(String subOrderId, String status);
}
