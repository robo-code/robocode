/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.version;


import net.sf.robocode.io.FileUtil;
import net.sf.robocode.io.RobocodeProperties;
import static net.sf.robocode.io.Logger.logError;
import static net.sf.robocode.io.Logger.logMessage;
import static net.sf.robocode.io.Logger.logWarning;
import net.sf.robocode.settings.ISettingsManager;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;


/**
 * @author Mathew A. Nelson (original)
 * @author Pavel Savara (original)
 * @author Flemming N. Larsen (contributor)
 */
public final class VersionManager implements IVersionManager {

	private static final String VERSION_FILE = "VERSION";
	private static final String UNKNOWN_VERSION = "unknown";

	private static Version version;

	private final boolean versionChanged;

	public VersionManager(ISettingsManager settingsManager) { // NO_UCD (unused code)
		if (settingsManager != null) {
			versionChanged = !settingsManager.getLastRunVersion().equals(getVersion());
			if (versionChanged) {
				settingsManager.setLastRunVersion(getVersion());
			}
		} else {
			versionChanged = false;			
		}
	}

	public String checkForNewVersion() {
		String newVersLine = null;
		InputStream inputStream = null;
		InputStreamReader inputStreamReader = null;
		BufferedReader reader = null;

		try {
			URL url = new URL("https://robocode.sourceforge.io/version/version.html");
			URLConnection urlConnection = url.openConnection();
			urlConnection.setConnectTimeout(5000);

			if (urlConnection instanceof HttpURLConnection) {
				logMessage("Update checking with http.");
				HttpURLConnection h = (HttpURLConnection) urlConnection;

				if (h.usingProxy()) {
					logMessage("http using proxy.");
				}
			}
			inputStream = urlConnection.getInputStream();
			inputStreamReader = new InputStreamReader(inputStream);
			reader = new BufferedReader(inputStreamReader);

			newVersLine = reader.readLine();
			
		} catch (MalformedURLException e) {
			logError("Unable to check for new version", e);
			newVersLine = null;
		} catch (IOException e) {
			logError("Unable to check for new version", e);
			newVersLine = null;
		} finally {
			FileUtil.cleanupStream(inputStream);
			FileUtil.cleanupStream(inputStreamReader);
			FileUtil.cleanupStream(reader);
		}
		return newVersLine;
	}

	public String getVersion() {
		return getVersionInstance().toString();
	}

	private static Version getVersionInstance() {
		if (version == null) {
			version = new Version(getVersionFromJar());
		}
		return version;
	}

	public boolean isLastRunVersionChanged() {
		return versionChanged;
	}

	public String getVersionN() {
		Version v = getVersionInstance();

		return v.getMajor() + "." + v.getMinor() + "." + v.getRevision() + "." + v.getBuild();
	}

	public int getVersionAsInt() {
		Version v = getVersionInstance();

		return (v.getMajor() << 24) + (v.getMinor() << 16) + (v.getRevision() << 8) + v.getBuild();
	}

	private static String getVersionFromJar() {
		try {
			URL versionUrl = VersionManager.class.getResource(VERSION_FILE);

			if (versionUrl != null) {
				URLConnection connection = versionUrl.openConnection();

				connection.setUseCaches(false);
				return readVersion(connection.getInputStream());
			}
			logError("No " + VERSION_FILE + " file in the Robocode jar");
		} catch (IOException e) {
			logError("Error while reading " + VERSION_FILE + " from the Robocode jar: " + e);
		}
		logWarning("Getting version from file");
		return getVersionFromFile();
	}

	private static String getVersionFromFile() {
		File dir = FileUtil.getCwd();

		if (RobocodeProperties.isTestingOn()) {
			dir = dir.getParentFile();
		}
		try {
			return readVersion(new FileInputStream(new File(dir, VERSION_FILE)));
		} catch (FileNotFoundException e) {
			logError("No " + VERSION_FILE + " file.");
		} catch (IOException e) {
			logError("IO Exception reading " + VERSION_FILE, e);
		}
		return UNKNOWN_VERSION;
	}

	private static String readVersion(InputStream inputStream) throws IOException {
		try (BufferedReader in = new BufferedReader(new InputStreamReader(inputStream))) {
			String version = in.readLine();

			return version == null || version.trim().isEmpty() ? UNKNOWN_VERSION : version.trim();
		}
	}
}
