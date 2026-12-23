package com.example.shop.model;

import org.mongodb.morphia.annotations.Entity;

/** A MongoDB document, not a JPA entity: must not become a table. */
@Entity("audit_events")
public class AuditEvent {
    private String message;
}
