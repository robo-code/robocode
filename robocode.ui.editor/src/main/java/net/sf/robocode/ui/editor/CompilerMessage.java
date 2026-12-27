/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * A line in the output of the compiler, which might tell the location of an error or a warning in a source file.
 */
final class CompilerMessage {

	// Robot.java:12: error: ';' expected
	private static final Pattern JAVAC_LOCATION = Pattern.compile("(.+\\.java):(\\d+): .*");

	// 1. ERROR in C:\robocode\robots\sample\Robot.java (at line 12)
	private static final Pattern ECJ_LOCATION = Pattern.compile("\\d+\\. [A-Z]+ in (.+\\.java) \\(at line (\\d+)\\)\\s*");

	private final String text;
	private final String fileName;
	private final int line;

	private CompilerMessage(String text, String fileName, int line) {
		this.text = text;
		this.fileName = fileName;
		this.line = line;
	}

	static CompilerMessage parse(String text) {
		for (Pattern pattern : new Pattern[] { JAVAC_LOCATION, ECJ_LOCATION }) {
			Matcher matcher = pattern.matcher(text);
			if (matcher.matches()) {
				try {
					return new CompilerMessage(text, matcher.group(1), Integer.parseInt(matcher.group(2)));
				} catch (NumberFormatException ignore) {} // Not a line number, as it is too large
			}
		}
		return new CompilerMessage(text, null, 0);
	}

	boolean hasLocation() {
		return fileName != null;
	}

	String getFileName() {
		return fileName;
	}

	/** Returns the line number, where the first line is 1. */
	int getLine() {
		return line;
	}

	/** Returns the text of the line, which is also the text shown and copied from the list of messages. */
	@Override
	public String toString() {
		return text;
	}
}
