package org.ikigaidigital.domain;

/**
 * The deposits with ids from {@code firstId} to {@code lastId}, both included.
 */
public record IdRange(int firstId, int lastId) {
}
