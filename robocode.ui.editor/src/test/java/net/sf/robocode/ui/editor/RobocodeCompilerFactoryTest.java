/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import org.junit.jupiter.api.Test;

import static net.sf.robocode.ui.editor.RobocodeCompilerFactory.upgradeSourceLevel;
import static org.junit.jupiter.api.Assertions.assertEquals;


public class RobocodeCompilerFactoryTest {

	private static final String ECJ = "java -cp compilers/* org.eclipse.jdt.internal.compiler.batch.Main";

	@Test
	public void oldSourceLevelsAreRaisedForEcj() {
		assertEquals("-source 1.8 -verbose -encoding UTF-8", upgradeSourceLevel(ECJ, "-source 1.5 -verbose -encoding UTF-8"));
		assertEquals("-verbose -source 1.8", upgradeSourceLevel(ECJ, "-verbose -source 7"));
	}

	@Test
	public void supportedSourceLevelsAreKeptForEcj() {
		for (String options : new String[] { "-source 1.8", "-source 11 -verbose", "-source 17", "-verbose", "" }) {
			assertEquals(options, upgradeSourceLevel(ECJ, options));
		}
	}

	@Test
	public void optionsForOtherCompilersAreKept() {
		assertEquals("-source 1.5", upgradeSourceLevel("javac", "-source 1.5"));
	}
}
