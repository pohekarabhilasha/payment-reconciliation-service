package com.abhilasha.reconciliation;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "jwt.secret=test-only-secret-that-is-long-enough-123")
class ReconciliationApplicationTests {

	@Test
	void contextLoads() {
	}

}
