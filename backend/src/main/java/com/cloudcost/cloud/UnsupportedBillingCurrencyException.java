package com.cloudcost.cloud;

import org.springframework.http.HttpStatus;

public class UnsupportedBillingCurrencyException extends BillingProviderException {
    private final String requestedCurrency;
    private final String actualCurrency;
    public UnsupportedBillingCurrencyException(String requested, String actual) {
        super("UNSUPPORTED_CURRENCY", "AWS Cost Explorer reported " + actual +
            "; requested currency " + requested + " is unsupported because currency conversion is not configured.",
            HttpStatus.UNPROCESSABLE_ENTITY);
        this.requestedCurrency = requested;
        this.actualCurrency = actual;
    }
    public String requestedCurrency() { return requestedCurrency; }
    public String actualCurrency() { return actualCurrency; }
}
