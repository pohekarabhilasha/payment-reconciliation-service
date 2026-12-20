package com.abhilasha.reconciliation.dto;

// How many rows were saved, and how many were skipped as duplicates
public record ImportResult(int imported, int skipped) {
}
