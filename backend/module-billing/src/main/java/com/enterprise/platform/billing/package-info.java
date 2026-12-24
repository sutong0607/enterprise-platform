/**
 * Billing module boundary: plans, tenant subscriptions, usage metering, bills, invoices and payment
 * callbacks. It is a self-contained modular-monolith module that talks to other modules only
 * through their public service interfaces; no other module reads billing tables directly.
 */
package com.enterprise.platform.billing;
