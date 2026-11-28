package com.opspilot.billing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Test mode only, and the HMAC is the standard one (D-082). */
class RazorpayGatewayTest {

    private static RazorpayGateway gateway(String keyId, String secret) {
        return new RazorpayGateway(keyId, secret, "", "http://127.0.0.1:1", JsonMapper.builder().build());
    }

    @Test
    void onlyTestKeysSwitchItOn() {
        assertThat(gateway("rzp_test_abc", "s").enabled()).isTrue();
        assertThat(gateway("rzp_live_abc", "s").enabled()).isFalse(); // never real money from this build
        assertThat(gateway("", "").enabled()).isFalse();
        assertThat(gateway("rzp_test_abc", "").enabled()).isFalse();
        assertThat(gateway("rzp_live_abc", "s").keyId()).isEmpty();
    }

    @Test
    void signaturesUseHmacSha256AndAWebhookNeedsItsSecret() {
        // RFC 4231-style known value for HMAC-SHA256("key", "The quick brown fox jumps over the lazy dog")
        assertThat(RazorpayGateway.hmac("key", "The quick brown fox jumps over the lazy dog"))
                .isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
        RazorpayGateway g = gateway("rzp_test_abc", "secret");
        assertThat(g.checkoutSignatureValid("order_1", "pay_1", RazorpayGateway.hmac("secret", "order_1|pay_1"))).isTrue();
        assertThat(g.checkoutSignatureValid("order_1", "pay_2", RazorpayGateway.hmac("secret", "order_1|pay_1"))).isFalse();
        assertThat(g.checkoutSignatureValid("order_1", "pay_1", null)).isFalse();
        assertThat(g.webhookSignatureValid("{}".getBytes(), RazorpayGateway.hmac("any", "{}"))).isFalse(); // no webhook secret set
    }
}
