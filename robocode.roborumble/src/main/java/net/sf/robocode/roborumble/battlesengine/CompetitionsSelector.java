/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.roborumble.battlesengine;


import static net.sf.robocode.roborumble.util.PropertiesUtil.getProperties;
import static net.sf.robocode.roborumble.util.PropertiesUtil.storeProperties;

import java.io.File;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

import net.sf.robocode.repository.CodeSizeCalculator;


/**
 * This class is used to control which competitions a robot is allowed to
 * participate in.
 * Reads a file with the battles to be runned and outputs the results in
 * another file.
 * Controlled by properties files.
 *
 * @author Albert Perez (original)
 * @author Flemming N. Larsen (contributor)
 */
public class CompetitionsSelector {
	private final String repository;
	private final String sizesfile;
	private final Properties sizes;
	/** The robots whose JAR file is there, but where the code size cannot be found, so it is only tried once. */
	private final Set<String> unreadable = new HashSet<String>();

	public CompetitionsSelector(String sizesfile, String repository) {
		this.repository = repository;
		// open sizes file
		this.sizesfile = sizesfile;

		sizes = getProperties(sizesfile);
	}

	/**
	 * Returns whether a robot is smaller than the maximum code size, or null if its code size is unknown, e.g. as its
	 * JAR file is missing or cannot be read. Use {@link #isCompetitorForSize} when null does not matter.
	 */
	public Boolean checkCompetitorForSize(String botName, long maxSize) {
		String name = botName.replace(' ', '_');

		// Read sizes
		long codeSize = Long.parseLong(sizes.getProperty(name, "0"));

		// Find out the size if not in the file
		boolean fileNeedsUpdate = false;

		if (codeSize == 0 && !unreadable.contains(name)) {
			File f = new File(repository + name + ".jar");
			if (f.exists()) {
				fileNeedsUpdate = true; // Bug-362

				Integer jarFileCodeSize = calculateCodeSize(f);
				if (jarFileCodeSize != null) {
					codeSize = jarFileCodeSize;
					sizes.setProperty(name, Long.toString(codeSize));
				} else {
					unreadable.add(name);
				}
			}
		}

		if (codeSize > 0) {
			// If the file needs update, then save the file
			if (fileNeedsUpdate) {
				storeProperties(sizes, sizesfile, "Bots code size");
			}

			// Check the code size
			return (codeSize < maxSize); // Bug-362
		} else {
			return null;
		}
	}

	/** Returns the code size of a JAR file, or null if it cannot be found. */
	Integer calculateCodeSize(File jarFile) {
		return CodeSizeCalculator.getJarFileCodeSize(jarFile);
	}

	/**
	 * Returns whether a robot is smaller than the maximum code size. A robot whose code size is unknown is not in the
	 * competition.
	 */
	public boolean isCompetitorForSize(String botName, long maxSize) {
		return Boolean.TRUE.equals(checkCompetitorForSize(botName, maxSize));
	}

	/**
	 * Returns whether both robots are smaller than the maximum code size. A robot whose code size is unknown, e.g. as
	 * its JAR file is missing, is not in the competition.
	 */
	public boolean checkCompetitorsForSize(String bot1, String bot2, long maxsize) {
		return isCompetitorForSize(bot1, maxsize) && isCompetitorForSize(bot2, maxsize);
	}
}
