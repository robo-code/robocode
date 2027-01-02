/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.battlesengine;


import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


public class CompetitionsSelectorTest {

	@TempDir
	Path dir;

	@Test
	public void aJarFileWithoutACodeSizeIsOnlyReadOnce() throws IOException {
		Path sizes = Files.write(dir.resolve("codesize.txt"), Collections.<String>emptyList());
		Files.write(dir.resolve("Unknown_1.0.jar"), new byte[] {1, 2, 3});
		List<String> read = new ArrayList<String>();

		CompetitionsSelector selector = new CompetitionsSelector(sizes.toString(), dir + "/") {
			@Override
			Integer calculateCodeSize(File jarFile) {
				read.add(jarFile.getName());
				return super.calculateCodeSize(jarFile);
			}
		};

		Assertions.assertNull(selector.checkCompetitorForSize("Unknown 1.0", 1500));
		Assertions.assertNull(selector.checkCompetitorForSize("Unknown 1.0", 750));
		Assertions.assertFalse(selector.isCompetitorForSize("Unknown 1.0", 250));
		Assertions.assertEquals(Collections.singletonList("Unknown_1.0.jar"), read);
	}
}
