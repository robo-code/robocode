/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import net.sf.robocode.ui.editor.theme.EditorThemePropertiesManager;
import net.sf.robocode.ui.editor.theme.IEditorThemeChangeListener;
import net.sf.robocode.ui.editor.theme.IEditorThemeProperties;
import org.fife.ui.rsyntaxtextarea.Style;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.fife.ui.rtextarea.Gutter;
import org.fife.ui.rtextarea.RTextScrollPane;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;


/**
 * Editor panel containing an editor pane with line numbers, and a status line. It shows the current editor theme.
 *
 * @author Flemming N. Larsen (original)
 */
@SuppressWarnings("serial")
public class EditorPanel extends JPanel {

	private final EditorPane editorPane = new EditorPane();
	private final RTextScrollPane scrollPane = new RTextScrollPane(editorPane);
	private final JLabel statusLabel = new JLabel();

	private final IEditorThemeChangeListener themeListener = this::applyTheme;

	public EditorPanel() {
		super(new BorderLayout());

		statusLabel.setOpaque(true);
		statusLabel.setBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6));

		add(scrollPane, BorderLayout.CENTER);
		add(statusLabel, BorderLayout.SOUTH);

		editorPane.addCaretListener(e -> updateStatus());

		updateStatus();
		applyTheme();
	}

	// The theme is only listened to while this panel is in a window, so a closed window can be garbage collected

	@Override
	public void addNotify() {
		super.addNotify();
		EditorThemePropertiesManager.addListener(themeListener);
		applyTheme(); // The theme might have been changed in the meantime
	}

	@Override
	public void removeNotify() {
		EditorThemePropertiesManager.removeListener(themeListener);
		super.removeNotify();
	}

	@Override
	public void requestFocus() {
		editorPane.requestFocusInWindow();
	}

	public EditorPane getEditorPane() {
		return editorPane;
	}

	private void updateStatus() {
		int line = editorPane.getCaretLineNumber() + 1;
		int column = editorPane.getCaretOffsetFromLineStart() + 1;

		statusLabel.setText("Line: " + line + ", Column: " + column);
	}

	private void applyTheme() {
		IEditorThemeProperties theme = EditorThemePropertiesManager.getCurrentEditorThemeProperties();
		Font font = EditorThemePropertiesManager.getEditorFont();
		Color textColor = theme.getNormalTextColor();

		editorPane.setFont(font);
		editorPane.setSyntaxScheme(createSyntaxScheme(theme, font));
		editorPane.setForeground(textColor);
		editorPane.setBackground(theme.getBackgroundColor());
		editorPane.setCaretColor(textColor);
		editorPane.setCurrentLineHighlightColor(theme.getHighlightedLineColor());
		editorPane.setSelectionColor(theme.getSelectionColor());
		editorPane.setSelectedTextColor(theme.getSelectedTextColor());
		editorPane.setUseSelectedTextColor(true);
		editorPane.setMatchedBracketBGColor(null); // Only a border, so the bracket is readable with all themes
		editorPane.setMatchedBracketBorderColor(textColor);

		scrollPane.getViewport().setBackground(theme.getBackgroundColor());

		Gutter gutter = scrollPane.getGutter();
		Color gutterBackground = theme.getLineNumberBackgroundColor();
		Color gutterForeground = theme.getLineNumberTextColor();

		statusLabel.setBackground(gutterBackground);
		statusLabel.setForeground(gutterForeground);

		gutter.setBackground(gutterBackground);
		gutter.setBorderColor(gutterBackground);
		gutter.setLineNumberFont(font);
		gutter.setLineNumberColor(gutterForeground);
		gutter.setCurrentLineNumberColor(gutterForeground);
		gutter.setFoldBackground(gutterBackground);
		gutter.setArmedFoldBackground(gutterBackground);
		gutter.setFoldIndicatorForeground(gutterForeground);
		gutter.setFoldIndicatorArmedForeground(gutterForeground);
	}

	private static SyntaxScheme createSyntaxScheme(IEditorThemeProperties theme, Font font) {
		SyntaxScheme scheme = new SyntaxScheme(false);

		Style normal = createStyle(theme.getNormalTextColor(), theme.getNormalTextStyle(), font);
		for (int type = 0; type < scheme.getStyleCount(); type++) {
			scheme.setStyle(type, normal);
		}

		setStyle(scheme, createStyle(theme.getKeywordTextColor(), theme.getKeywordTextStyle(), font),
				TokenTypes.RESERVED_WORD, TokenTypes.RESERVED_WORD_2, TokenTypes.DATA_TYPE);
		setStyle(scheme, createStyle(theme.getLiteralTextColor(), theme.getLiteralTextStyle(), font),
				TokenTypes.LITERAL_BOOLEAN);
		setStyle(scheme, createStyle(theme.getQuotedTextColor(), theme.getQuotedTextStyle(), font),
				TokenTypes.LITERAL_STRING_DOUBLE_QUOTE, TokenTypes.LITERAL_CHAR,
				TokenTypes.ERROR_STRING_DOUBLE, TokenTypes.ERROR_CHAR);
		setStyle(scheme, createStyle(theme.getAnnotationTextColor(), theme.getAnnotationTextStyle(), font),
				TokenTypes.ANNOTATION);
		setStyle(scheme, createStyle(theme.getCommentTextColor(), theme.getCommentTextStyle(), font),
				TokenTypes.COMMENT_EOL, TokenTypes.COMMENT_MULTILINE, TokenTypes.COMMENT_DOCUMENTATION,
				TokenTypes.COMMENT_KEYWORD, TokenTypes.COMMENT_MARKUP);
		return scheme;
	}

	private static Style createStyle(Color color, FontStyle fontStyle, Font font) {
		return new Style(color, null, font.deriveFont(fontStyle.getFontStyleFlags()));
	}

	private static void setStyle(SyntaxScheme scheme, Style style, int... tokenTypes) {
		for (int type : tokenTypes) {
			scheme.setStyle(type, style);
		}
	}
}
