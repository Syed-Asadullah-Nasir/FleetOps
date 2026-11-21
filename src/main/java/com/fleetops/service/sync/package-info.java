/**
 * Keeps several application windows on one database up to date (FR-43, NFR-02): the change poller looks for
 * changes made by other windows and announces them through the same event publisher the screens already listen
 * to.
 */
package com.fleetops.service.sync;
