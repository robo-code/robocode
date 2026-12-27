/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Tests that the locations of errors are found in the output of javac and ECJ.
 */
class CompilerMessageTest {

	@Test
	void findsTheLocationInTheOutputOfJavac() {
		assertLocation("C:\\my robots\\sample\\Crazy.java", 12,
				"C:\\my robots\\sample\\Crazy.java:12: error: ';' expected");
		assertLocation("robots/sample/Crazy.java", 7,
				"robots/sample/Crazy.java:7: warning: [deprecation] show() in Component has been deprecated");
	}

	@Test
	void findsTheLocationInTheOutputOfEcj() {
		assertLocation("C:\\my robots\\sample\\Crazy.java", 12,
				"1. ERROR in C:\\my robots\\sample\\Crazy.java (at line 12)");
		assertLocation("/home/me/robots/sample/Crazy.java", 3,
				"12. WARNING in /home/me/robots/sample/Crazy.java (at line 3)");
	}

	@Test
	void otherLinesHaveNoLocation() {
		for (String text : new String[] { "", "    int x = 1", "    ^", "1 error", "----------",
				"Note: Crazy.java uses unchecked or unsafe operations.", "A.java:99999999999: error: x" }) {
			assertFalse(CompilerMessage.parse(text).hasLocation(), text);
			assertEquals(text, CompilerMessage.parse(text).toString());
		}
	}

	private static void assertLocation(String fileName, int line, String text) {
		CompilerMessage message = CompilerMessage.parse(text);

		assertEquals(fileName, message.getFileName());
		assertEquals(line, message.getLine());
	}
}
