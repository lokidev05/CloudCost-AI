package com.cloudcost.service;

public class CsvImportException extends RuntimeException {
    private final int rejected;

    public CsvImportException(String message, int rejected) {
        super(message);
        this.rejected = rejected;
    }

    public int getRejected() { return rejected; }
}
