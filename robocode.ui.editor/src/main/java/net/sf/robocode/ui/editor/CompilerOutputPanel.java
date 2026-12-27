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

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Point;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.TextAttribute;
import java.io.File;
import java.util.Collections;
import java.util.function.Consumer;


/**
 * Panel showing the output of the compiler. Clicking on an error, or pressing Enter on it, goes to its source line.
 * The methods for changing the output can be called from any thread.
 */
@SuppressWarnings("serial")
class CompilerOutputPanel extends JPanel {

	private final DefaultListModel<CompilerMessage> messages = new DefaultListModel<>();
	private final JList<CompilerMessage> messageList = new JList<>(messages);
	private final JLabel statusLabel = new JLabel();
	private final JPanel header = new JPanel(new BorderLayout());
	private final Consumer<CompilerMessage> onOpenLocation;

	private final IEditorThemeChangeListener themeListener = this::applyTheme;

	/**
	 * @param onOpenLocation is called with a message that has a location, when the user wants to go to it.
	 */
	CompilerOutputPanel(Consumer<CompilerMessage> onOpenLocation) {
		super(new BorderLayout());
		this.onOpenLocation = onOpenLocation;

		JButton closeButton = CloseButton.create("Close the compiler output", () -> setVisible(false));

		header.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 2));
		header.add(statusLabel, BorderLayout.CENTER);
		header.add(closeButton, BorderLayout.EAST);

		messageList.setCellRenderer(new MessageRenderer());
		messageList.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseClicked(MouseEvent e) {
				if (SwingUtilities.isLeftMouseButton(e) && !e.isShiftDown() && !e.isControlDown()) {
					openLocation(messageAt(e.getPoint()));
				}
			}
		});
		messageList.addMouseMotionListener(new MouseAdapter() {
			@Override
			public void mouseMoved(MouseEvent e) {
				CompilerMessage message = messageAt(e.getPoint());
				boolean isLink = message != null && message.hasLocation();
				messageList.setCursor(Cursor.getPredefinedCursor(isLink ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
			}
		});
		messageList.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "open-location");
		messageList.getActionMap().put("open-location", new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				openLocation(messageList.getSelectedValue());
			}
		});

		add(header, BorderLayout.NORTH);
		add(new JScrollPane(messageList), BorderLayout.CENTER);

		applyTheme();
	}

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

	/** Shows this panel without any messages. */
	void start(String status) {
		SwingUtilities.invokeLater(() -> {
			messages.clear();
			statusLabel.setText(status);
			setVisible(true);
		});
	}

	void setStatus(String status) {
		SwingUtilities.invokeLater(() -> statusLabel.setText(status));
	}

	void append(String line) {
		// Tabs are not shown in a list
		CompilerMessage message = CompilerMessage.parse(line.replace("\t", "    "));
		SwingUtilities.invokeLater(() -> messages.addElement(message));
	}

	private CompilerMessage messageAt(Point point) {
		int index = messageList.locationToIndex(point);
		return index >= 0 && messageList.getCellBounds(index, index).contains(point) ? messages.get(index) : null;
	}

	private void openLocation(CompilerMessage message) {
		if (message != null && message.hasLocation()) {
			onOpenLocation.accept(message);
		}
	}

	private void applyTheme() {
		IEditorThemeProperties theme = EditorThemePropertiesManager.getCurrentEditorThemeProperties();

		messageList.setFont(EditorThemePropertiesManager.getEditorFont());
		messageList.setBackground(theme.getBackgroundColor());
		messageList.setForeground(theme.getNormalTextColor());
		messageList.setSelectionBackground(theme.getSelectionColor());
		messageList.setSelectionForeground(theme.getSelectedTextColor());
		header.setBackground(theme.getLineNumberBackgroundColor());
		statusLabel.setForeground(theme.getLineNumberTextColor());
	}


	/** Shows the messages with a location as links. */
	private static class MessageRenderer extends DefaultListCellRenderer {

		@Override
		public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected,
				boolean cellHasFocus) {
			super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);

			putClientProperty("html.disable", Boolean.TRUE); // Show the output as it is
			CompilerMessage message = (CompilerMessage) value;
			String text = message.toString();
			setText(text.isEmpty() ? " " : text); // An empty line needs a height
			setToolTipText(message.getFileName());

			if (message.hasLocation()) {
				// A long path would hide the line number and the error
				setText(text.replace(message.getFileName(), new File(message.getFileName()).getName()));
				Font font = getFont();
				setFont(font.deriveFont(Collections.singletonMap(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON)));
				if (!isSelected) {
					setForeground(EditorThemePropertiesManager.getCurrentEditorThemeProperties().getQuotedTextColor());
				}
			}
			return this;
		}
	}
}
