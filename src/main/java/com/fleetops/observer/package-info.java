/**
 * Events and listeners that carry changes from services to the user interface (Observer pattern,
 * NFR-16).
 *
 * <h2>Why the Observer pattern</h2>
 * <p>New alerts, moving vessels, incidents and chat messages must appear on the dashboard and on the
 * map without the user reloading anything, and map changes must be visible within one second
 * (FR-43, NFR-02). The service layer must not know about Swing, because each layer may depend only
 * on the layer below it (NFR-14). The Observer pattern solves both:
 * <ul>
 *   <li>A service announces what happened by publishing a {@link com.fleetops.observer.FleetEvent}
 *       to the {@link com.fleetops.observer.FleetEventPublisher}; it does not call any screen.</li>
 *   <li>A screen implements {@link com.fleetops.observer.FleetEventListener}, subscribes once and
 *       is told right away, so no polling timer is needed.</li>
 *   <li>A new listener, for example another panel, is added by subscribing it; no service changes.</li>
 *   <li>Tests subscribe a plain listener and check which events a service published, without any
 *       window.</li>
 * </ul>
 *
 * <h2>Who publishes and who listens</h2>
 * <p>Alert, incident, chat and simulation services publish; the alert panel, the live map and the
 * chat panel listen. Events are delivered on the publishing thread, so a Swing listener hands the
 * work to the Swing thread with {@code SwingUtilities.invokeLater} (NFR-03).
 */
package com.fleetops.observer;
