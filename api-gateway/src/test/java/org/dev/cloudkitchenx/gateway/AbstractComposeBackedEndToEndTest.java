package org.dev.cloudkitchenx.gateway;

import org.junit.jupiter.api.Tag;

/**
 * Shared marker base for Phase 17.2 compose-backed end-to-end tests.
 *
 * <p>These scenarios are intentionally deferred until the full Docker Compose stack is
 * brought up specifically for end-to-end verification. Concrete subclasses stay disabled
 * so the regular module test suite remains fast and deterministic.</p>
 */
@Tag("phase17-e2e")
abstract class AbstractComposeBackedEndToEndTest {

	protected static final String PHASE_17_2_DEFERRED_MESSAGE =
			"Phase 17.2 remains deferred; enable and implement once the full compose-backed "
					+ "verification workflow is resumed.";
}

