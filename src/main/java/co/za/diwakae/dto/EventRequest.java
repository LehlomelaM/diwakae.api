package co.za.diwakae.dto;

import java.time.Instant;

public record EventRequest(String title, String description, Instant eventDate, String location) {
}