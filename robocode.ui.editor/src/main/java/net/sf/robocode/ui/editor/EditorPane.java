/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import org.fife.ui.rsyntaxtextarea.DocumentRange;
import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.RSyntaxUtilities;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;

import javax.swing.KeyStroke;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;

import static net.sf.robocode.ui.util.ShortcutUtil.MENU_SHORTCUT_KEY_MASK;


/**
 * Editor pane used for editing source code.
 *
 * @author Flemming N. Larsen (original)
 */
@SuppressWarnings("serial")
public class EditorPane extends RSyntaxTextArea {

	private static final int TAB_SIZE = 4;

	private String savedText; // Is null when the text has never been saved
	private boolean isLoading;

	public EditorPane() {
		setSyntaxEditingStyle(SyntaxConstants.SYNTAX_STYLE_JAVA);
		((RSyntaxDocument) getDocument()).setSyntaxStyle(new RobotTokenMaker());
		setCodeFoldingEnabled(true);
		setHyperlinksEnabled(false);
		setTabSize(TAB_SIZE);

		// These keys are bound in the text component, but are used by the menu bar, which only gets the keys that the
		// text component does not use
		releaseKey(KeyEvent.VK_H); // Replace
		releaseKey(KeyEvent.VK_J); // New JuniorRobot
	}

	private void releaseKey(int keyCode) {
		// "none" is the Swing convention for removing a binding of a parent input map
		getInputMap().put(KeyStroke.getKeyStroke(keyCode, MENU_SHORTCUT_KEY_MASK), "none");
	}

	/**
	 * Loads a source text, which replaces the current text and becomes the saved text. It cannot be undone.
	 */
	public void load(Reader reader) throws IOException {
		isLoading = true;
		try {
			// Remembers the line separator of the text, which is used when writing the text again
			read(reader, null);
			setCaretPosition(0);
			discardAllEdits();
			markSaved();
		} finally {
			isLoading = false;
		}
	}

	/**
	 * @see #load(Reader)
	 */
	public void load(String text) {
		try {
			load(new StringReader(text));
		} catch (IOException e) {
			throw new IllegalStateException(e); // Cannot happen when reading from a string
		}
	}

	/**
	 * Marks the current text as being saved.
	 */
	public void markSaved() {
		savedText = getText();
	}

	/**
	 * Marks the current text as not being saved, no matter what it is, until {@link #markSaved()} is called.
	 */
	public void markUnsaved() {
		savedText = null;
	}

	/**
	 * Checks if the text differs from the saved text, i.e. undoing all changes since the text was saved makes it
	 * unmodified again. A text that has never been saved is always modified.
	 */
	public boolean isModified() {
		return !isLoading && (savedText == null || getDocument().getLength() != savedText.length()
				|| !savedText.equals(getText()));
	}

	/**
	 * Selects a text range and makes sure it is visible, also if it is inside a collapsed fold.
	 */
	public void selectAndShow(int start, int end) {
		RSyntaxUtilities.selectAndPossiblyCenter(this, new DocumentRange(start, end), true);
	}

	/**
	 * Moves the cursor to the start of a line and makes sure it is visible.
	 *
	 * @param line is the line number, where the first line is 1. The last line is used if the line does not exist.
	 */
	public void goToLine(int line) {
		int index = Math.max(0, Math.min(line, getLineCount()) - 1);
		int offset = getDocument().getDefaultRootElement().getElement(index).getStartOffset();

		selectAndShow(offset, offset);
	}
}
