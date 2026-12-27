/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;

import net.sf.robocode.ui.editor.theme.EditorThemeProperties;
import net.sf.robocode.ui.editor.theme.EditorThemePropertiesManager;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextAreaEditorKit;
import org.fife.ui.rsyntaxtextarea.Token;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.text.DefaultEditorKit;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.StringWriter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Tests the text component of the Robot Editor.
 */
class EditorPaneTest {

	private EditorPanel panel;
	private EditorPane pane;

	@BeforeEach
	void setUp() {
		// The menu shortcut key cannot be read without a display, e.g. on a build server
		assumeFalse(GraphicsEnvironment.isHeadless(), "Needs a display");
		panel = new EditorPanel();
		pane = panel.getEditorPane();
	}

	@Test
	void loadedTextIsUnmodifiedAndCannotBeUndone() {
		pane.load("class A {}\n");

		assertFalse(pane.isModified());
		assertFalse(pane.canUndo());
		assertEquals(0, pane.getCaretPosition());
	}

	@Test
	void textIsModifiedUntilItIsTheSavedTextAgain() {
		pane.load("class A {}\n");

		pane.insert("x", 0);
		assertTrue(pane.isModified());
		pane.undoLastAction();
		assertFalse(pane.isModified());

		pane.insert("y", 0);
		pane.markSaved();
		assertFalse(pane.isModified());
		pane.undoLastAction();
		assertTrue(pane.isModified(), "The text differs from the saved text");
	}

	@Test
	void keepsTheLineSeparatorOfTheFile() throws Exception {
		for (String text : Arrays.asList("class A {\r\n}\r\n", "class A {\n}\n")) {
			pane.load(text);
			StringWriter out = new StringWriter();
			pane.write(out);

			assertEquals(text, out.toString());
			assertFalse(pane.getText().contains("\r"));
		}
	}

	@Test
	void undoAfterBlockIndentationIsDoneInSteps() throws Exception {
		pane.load("a;\nb;\n");
		pane.select(0, 5);
		run(DefaultEditorKit.insertTabAction);
		assertEquals("\ta;\n\tb;\n", pane.getText());

		pane.insert("c;\n", pane.getDocument().getLength());
		pane.undoLastAction();
		assertEquals("\ta;\n\tb;\n", pane.getText());
		pane.undoLastAction();
		assertEquals("a;\nb;\n", pane.getText());
	}

	@Test
	void shiftTabUnindentsTheSelectedLines() throws Exception {
		pane.load("\ta;\n\tb;\n");
		pane.select(0, 6);
		run(RSyntaxTextAreaEditorKit.rstaDecreaseIndentAction);
		assertEquals("a;\nb;\n", pane.getText());
	}

	@Test
	void enterAfterCurlyBraceMakesAnIndentedBlock() throws Exception {
		pane.load("\tvoid run() {");
		pane.setCaretPosition(pane.getDocument().getLength());
		run(DefaultEditorKit.insertBreakAction);
		assertEquals("\tvoid run() {\n\t\t\n\t}\n", pane.getText());
	}

	@Test
	void usesTheColorsOfTheTheme() {
		EditorThemeProperties theme = EditorThemePropertiesManager.getCurrentEditorThemeProperties();
		Color oldLiteralColor = theme.getLiteralTextColor();
		theme.setLiteralTextColor(Color.ORANGE);
		try {
			panel = new EditorPanel();
			pane = panel.getEditorPane();
			pane.load("@A class B { Object o = null; boolean b = true; String s = \"q\"; } // c");

			assertEquals(theme.getAnnotationTextColor(), colorOf("@A"));
			assertEquals(theme.getKeywordTextColor(), colorOf("class"));
			assertEquals(theme.getKeywordTextColor(), colorOf("boolean"));
			assertEquals(Color.ORANGE, colorOf("null"));
			assertEquals(Color.ORANGE, colorOf("true"));
			assertEquals(theme.getQuotedTextColor(), colorOf("\"q\""));
			assertEquals(theme.getNormalTextColor(), colorOf("String"));
			assertEquals(theme.getCommentTextColor(), colorOf("// c"));
		} finally {
			theme.setLiteralTextColor(oldLiteralColor);
		}
	}

	@Test
	void followsTheThemeOnlyWhileInAWindow() {
		EditorThemeProperties theme = EditorThemePropertiesManager.getCurrentEditorThemeProperties();
		Color oldColor = theme.getBackgroundColor();
		JFrame frame = new JFrame();
		try {
			frame.setContentPane(panel);
			frame.pack();
			theme.setBackgroundColor(Color.PINK);
			assertEquals(Color.PINK, pane.getBackground());

			frame.dispose();
			theme.setBackgroundColor(Color.CYAN);
			assertEquals(Color.PINK, pane.getBackground());
		} finally {
			frame.dispose();
			theme.setBackgroundColor(oldColor);
		}
	}

	@Test
	void doesNotUseTheKeysOfTheMenuBar() {
		// These do the same in the text component as in the menu
		List<String> sameInBoth = Arrays.asList("Undo", "Redo", "Cut", "Copy", "Paste", "Delete", "Select All");

		RobocodeEditorMenuBar menuBar = new RobocodeEditorMenuBar(null);
		for (int i = 0; i < menuBar.getMenuCount(); i++) {
			for (JMenuItem item : items(menuBar.getMenu(i))) {
				if (item.getAccelerator() != null && !sameInBoth.contains(item.getText())) {
					Object key = pane.getInputMap().get(item.getAccelerator());
					assertTrue(key == null || pane.getActionMap().get(key) == null,
							item.getText() + " is hidden by " + key);
				}
			}
		}
	}

	@Test
	void largeFileIsFastAndHighlighted() {
		StringBuilder source = new StringBuilder("class A {\n");
		for (int i = 0; i < 20000; i++) {
			source.append("\tint field").append(i).append(" = Math.max(").append(i).append(", 1);\n");
		}
		source.append("\tboolean last;\n}\n");

		// Takes some 0.2 s, where the text component before took minutes, and the highlighting stopped working
		assertTimeout(Duration.ofSeconds(10), () -> {
			pane.load(source.toString());
			for (int i = 0; i < 50; i++) {
				pane.insert("x", pane.getDocument().getLength() - 3);
			}
			assertEquals(EditorThemePropertiesManager.getCurrentEditorThemeProperties().getKeywordTextColor(),
					colorOf("boolean"));
		});
	}

	@Test
	void replaceAllIsLiteralAndCanBeUndone() {
		EditWindow window = new EditWindow(null, new RobocodeEditor(null, null), new java.io.File("."));
		window.getEditorPane().load("a.b a.b axb");
		RobocodeEditor editor = new RobocodeEditor(null, null) {
			@Override
			public EditWindow getActiveWindow() {
				return window;
			}
		};
		FindReplaceDialog dialog = new FindReplaceDialog(editor);
		dialog.getFindTextField().setText("a.b");
		dialog.getReplaceTextField().setText("$1\\");

		dialog.doReplaceAll();
		assertEquals("$1\\ $1\\ axb", window.getEditorPane().getText());
		assertTrue(window.modified);

		window.getEditorPane().undoLastAction();
		assertEquals("a.b a.b axb", window.getEditorPane().getText());
		assertFalse(window.modified);

		dialog.findNext();
		assertEquals("a.b", window.getEditorPane().getSelectedText());
	}

	private void run(String actionName) throws Exception {
		// The caret only follows inserted text on the event dispatch thread
		SwingUtilities.invokeAndWait(() -> pane.getActionMap().get(actionName).actionPerformed(
				new ActionEvent(pane, ActionEvent.ACTION_PERFORMED, null)));
	}

	private Color colorOf(String text) {
		Token token = pane.modelToToken(pane.getText().indexOf(text));
		return pane.getForegroundForToken(token);
	}

	private static List<JMenuItem> items(JMenu menu) {
		List<JMenuItem> items = new ArrayList<>();
		for (Component c : menu.getMenuComponents()) {
			if (c instanceof JMenu) {
				items.addAll(items((JMenu) c));
			} else if (c instanceof JMenuItem) {
				items.add((JMenuItem) c);
			}
		}
		return items;
	}
}
