/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.version;


import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;


public class VersionManagerTest {

	@Test
	public void versionIsReadFromVersionFile() throws Exception {
		String expected = Files.readString(Paths.get("../VERSION")).trim();

		assertEquals(expected, new VersionManager(null).getVersion());
	}
}
