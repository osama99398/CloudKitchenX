package org.dev.cloudkitchenx.gateway;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Placeholder for the compose-backed optimistic-locking concurrency scenario in Roadmap 17.2.
 */
@Disabled(AbstractComposeBackedEndToEndTest.PHASE_17_2_DEFERRED_MESSAGE)
class ConcurrentOrderPlacementTest extends AbstractComposeBackedEndToEndTest {

	@Test
	void shouldAllowExactlyOneSuccessForScarceInventory() {
		// Intentionally left as a deferred Phase 17.2 scenario.
	}
}

