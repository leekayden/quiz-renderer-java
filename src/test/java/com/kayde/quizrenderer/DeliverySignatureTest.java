package com.kayde.quizrenderer;

import com.kayde.quizrenderer.core.external.DeliveryService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Signature parity with the web app's signPayload (Node crypto.createHmac). */
class DeliverySignatureTest {

    @Test
    void hmacMatchesWebVector() {
        String signature = DeliveryService.signPayload(
                "topsecret", "1761234567", "{\"a\":1}");
        assertThat(signature).isEqualTo(
                "13975db4ba9ae7ba85f4354f6e7788c64d010870451184c9d98d16507f4be38f");
    }
}
