package com.cloudcost.service;

public class DuplicateImportException extends RuntimeException {
    private final int rejected;

    public DuplicateImportException(int rejected) {
        super("This CSV file has already been imported.");
        this.rejected = rejected;
    }

    public int getRejected() { return rejected; }
}
