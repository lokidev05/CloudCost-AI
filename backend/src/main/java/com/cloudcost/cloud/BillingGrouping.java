package com.cloudcost.cloud;

public enum BillingGrouping {
    NONE(null), SERVICE("SERVICE"), REGION("REGION");
    private final String awsDimension;
    BillingGrouping(String awsDimension) { this.awsDimension = awsDimension; }
    public String awsDimension() { return awsDimension; }
}
