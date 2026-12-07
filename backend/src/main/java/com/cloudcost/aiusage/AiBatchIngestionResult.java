package com.cloudcost.aiusage;

public record AiBatchIngestionResult(String providerId,String sourceId,int received,int accepted,int duplicates) {}
