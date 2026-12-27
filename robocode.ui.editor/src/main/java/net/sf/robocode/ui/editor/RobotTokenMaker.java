/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.fife.ui.rsyntaxtextarea.modes.JavaTokenMaker;


/**
 * Finds the Java tokens to highlight. It handles {@code null} as a literal like {@code true} and {@code false}, as the
 * editor themes have one color for these, whereas RSyntaxTextArea handles {@code null} as a keyword.
 */
class RobotTokenMaker extends JavaTokenMaker {

	@Override
	public void addToken(char[] array, int start, int end, int tokenType, int startOffset, boolean hyperlink) {
		boolean isNull = tokenType == TokenTypes.RESERVED_WORD && end - start == 3
				&& array[start] == 'n' && array[start + 1] == 'u' && array[start + 2] == 'l' && array[end] == 'l';

		super.addToken(array, start, end, isNull ? TokenTypes.LITERAL_BOOLEAN : tokenType, startOffset, hyperlink);
	}
}
