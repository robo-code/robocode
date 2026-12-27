/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Tests the tabs of the Robot Editor.
 */
class EditorTabsTest {

	@TempDir
	Path directory;

	private RobocodeEditor editor;

	@BeforeEach
	void setUp() {
		// The menu shortcut key cannot be read without a display, e.g. on a build server
		assumeFalse(GraphicsEnvironment.isHeadless(), "Needs a display");
		editor = new RobocodeEditor(null, null);
	}

	@Test
	void opensAFileOnlyOnce() throws Exception {
		File a = createFile("A.java", "class A {}");
		File b = createFile("B.java", "class B {}");

		EditWindow windowA = editor.openFile(a);
		EditWindow windowB = editor.openFile(b);
		assertSame(windowB, editor.getActiveWindow());

		assertSame(windowA, editor.openFile(new File(a.getParentFile(), "." + File.separator + "A.java")));
		assertSame(windowA, editor.getActiveWindow());
		assertEquals(2, editor.getEditWindows().size());

		windowA.close();
		assertSame(windowB, editor.getActiveWindow());
		windowB.close();
		assertNull(editor.getActiveWindow());
	}

	@Test
	void saveIsForTheSelectedTab() throws Exception {
		EditWindow a = editor.openFile(createFile("A.java", "class A {}"));
		EditWindow b = editor.openFile(createFile("B.java", "class B {}"));
		JMenuItem save = ((RobocodeEditorMenuBar) editor.getJMenuBar()).getFileSaveMenuItem();

		a.getEditorPane().insert("x", 0);
		assertEquals("A.java *", a.getTitle());
		assertFalse(save.isEnabled(), "The selected tab is not changed");
		editor.showTab(a);
		assertTrue(save.isEnabled());
		editor.showTab(b);
		assertFalse(save.isEnabled());
	}

	@Test
	void goesToTheLineOfACompilerError() throws Exception {
		File file = createFile("A.java", "class A {\n\tint x\n}\n");

		editor.openLocation(CompilerMessage.parse(file.getPath() + ":2: error: ';' expected"));

		assertEquals("A.java", editor.getActiveWindow().getTitle());
		assertEquals(1, editor.getActiveWindow().getEditorPane().getCaretLineNumber());

		// The line might have been removed since the file was compiled
		editor.openLocation(CompilerMessage.parse(file.getPath() + ":200: error: ';' expected"));
		assertEquals(3, editor.getActiveWindow().getEditorPane().getCaretLineNumber());
	}

	@Test
	void newFileIsMarkedUntilItIsSavedAndAgainWhenChanged() throws Exception {
		editor.createNewJavaFile();
		EditWindow window = editor.getActiveWindow();
		JMenuItem save = ((RobocodeEditorMenuBar) editor.getJMenuBar()).getFileSaveMenuItem();

		assertEquals("Untitled *", window.getTitle());
		assertTrue(save.isEnabled());

		// Undoing a change does not make a new file saved
		window.getEditorPane().insert("x", 0);
		window.getEditorPane().undoLastAction();
		assertEquals("Untitled *", window.getTitle());

		window.getEditorPane().setText("// No class, so the file can have any name\n");
		window.setFileName(directory.resolve("New.java").toString());
		assertEquals("New.java *", window.getTitle());
		assertTrue(window.fileSave(false));
		assertEquals("New.java", window.getTitle());
		assertFalse(save.isEnabled());

		window.getEditorPane().insert("x", 0);
		assertEquals("New.java *", window.getTitle());
		assertTrue(save.isEnabled());
		assertTrue(window.fileSave(false));
		assertEquals("New.java", window.getTitle());

		window.getEditorPane().undoLastAction();
		assertEquals("New.java *", window.getTitle(), "The text differs from the saved file");
	}

	private File createFile(String name, String text) throws Exception {
		return Files.write(directory.resolve(name), text.getBytes(StandardCharsets.UTF_8)).toFile();
	}
}
