/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;


/**
 * Creates the small buttons with a cross for closing tabs and panels.
 */
final class CloseButton {

	private CloseButton() {}

	static JButton create(String toolTip, Runnable action) {
		JButton button = new JButton(new CrossIcon());

		button.setToolTipText(toolTip);
		button.getAccessibleContext().setAccessibleName(toolTip);
		button.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
		button.setContentAreaFilled(false);
		button.setFocusable(false);
		button.setRolloverEnabled(true);
		button.addActionListener(e -> action.run());
		return button;
	}


	private static class CrossIcon implements Icon {
		private static final int SIZE = 8;

		@Override
		public int getIconWidth() {
			return SIZE;
		}

		@Override
		public int getIconHeight() {
			return SIZE;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y) {
			Graphics2D g2 = (Graphics2D) g.create();
			boolean isHovered = ((JButton) c).getModel().isRollover();

			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setStroke(new BasicStroke(1.5f));
			g2.setColor(isHovered ? Color.RED : Color.GRAY);
			g2.drawLine(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1);
			g2.drawLine(x + 1, y + SIZE - 1, x + SIZE - 1, y + 1);
			g2.dispose();
		}
	}
}
