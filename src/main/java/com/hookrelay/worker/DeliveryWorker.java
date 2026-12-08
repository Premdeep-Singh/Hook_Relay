package com.hookrelay.worker;

import com.hookrelay.model.WebhookEvent;
import com.hookrelay.service.DeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DeliveryWorker implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final WebhookEvent event;
    private final String claimToken;
    private final DeliveryService deliveryService;
    private final Runnable onFinish;

    public DeliveryWorker(
            WebhookEvent event,
            String claimToken,
            DeliveryService deliveryService,
            Runnable onFinish
    ) {
        this.event = event;
        this.claimToken = claimToken;
        this.deliveryService = deliveryService;
        this.onFinish = onFinish;
    }

    @Override
    public void run() {
        try {
            deliveryService.deliver(event, claimToken);
        } catch (Exception ex) {
            log.error("Unexpected error delivering event {}: {}", event.getId(), ex.getMessage(), ex);
        } finally {
            onFinish.run();
        }
    }
}
