package com.marketplace.payment.gateway;

import java.math.BigDecimal;

/**
 * Gateway de desarrollo: evita llamar a Mercado Pago cuando no hay token.
 * Genera una preferencia determinística para poder probar el flujo local.
 */
public class LocalSandboxGateway implements MercadoPagoGateway {

    @Override
    public Preference createPreference(String paymentId, BigDecimal amountArs, String description) {
        String preferenceId = "pref-" + paymentId;
        return new Preference(preferenceId,
                "https://sandbox.mercadopago.com.ar/checkout/v1/redirect?pref_id=" + preferenceId);
    }
}
