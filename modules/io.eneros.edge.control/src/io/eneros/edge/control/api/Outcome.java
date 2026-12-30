package io.eneros.edge.control.api;

import io.eneros.edge.limits.api.LimitState;

/**
 * What became of the requests of a Controller in a control cycle.
 *
 * @param priority     its place in the order, 1 is the highest. 0 if it is not in the
 *                     order
 * @param isActive     true if it sets the effective setpoint of at least one asset
 * @param limitState   what the hardware limits did with its requests
 * @param overriddenBy the Controllers that overrode its requests, or empty
 */
public record Outcome(int priority, boolean isActive, LimitState limitState, String overriddenBy) {
}
