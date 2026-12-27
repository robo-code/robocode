/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import net.sf.robocode.io.FileUtil;
import net.sf.robocode.io.Logger;
import net.sf.robocode.repository.CodeSizeCalculator;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;


/**
 * @author Mathew A. Nelson (original)
 * @author Flemming N. Larsen (contributor)
 */
public class RobocodeCompiler {

	private final String compilerBinary;
	private final RobocodeEditor editor;
	private final String compilerOptions;
	private final String compilerClassPath;

	protected RobocodeCompiler(RobocodeEditor editor, String binary, String options, String classPath) {
		super();
		this.compilerBinary = binary;
		this.compilerOptions = options;
		this.compilerClassPath = classPath;
		this.editor = editor;
	}

	public void compile(String directory, String fileName) {
		fileName = FileUtil.quoteFileName(fileName);

		CompilerOutputPanel output = editor.getCompilerOutput();

		output.start("Compiling...");

		try {
			StringBuffer command = new StringBuffer(compilerBinary).append(' ').append(compilerOptions).append(' ').append(compilerClassPath).append(' ').append(
					fileName);

			Logger.logMessage("Compile command: " + command);

			ProcessBuilder pb = new ProcessBuilder(command.toString().split(" "));

			pb.redirectErrorStream(true);
			pb.directory(FileUtil.getCwd());
			Process p = pb.start();

			// The waitFor() must done after reading the input and error stream of the process
			try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
				String line;
				while ((line = reader.readLine()) != null) {
					// The -verbose option, which is used by default, writes a line in brackets for each class
					if (!line.startsWith("[")) {
						output.append(line);
					}
				}
			}
			p.waitFor();

			if (p.exitValue() == 0) {
				output.setStatus("Compiled successfully");
			} else {
				output.setStatus("Compile failed (" + p.exitValue() + ")");
			}
		} catch (IOException e) {
			output.append("Unable to compile!");
			output.append("Exception was: " + e);
			output.append("Does " + compilerBinary + " exist?");
			output.setStatus("Exception while compiling");
		} catch (InterruptedException e) {
			// Immediately reasserts the exception by interrupting the caller thread itself
			Thread.currentThread().interrupt();

			output.setStatus("Compile interrupted");
		}

		Integer codesize = CodeSizeCalculator.getDirectoryCodeSize(new File(directory));
		if (codesize != null) {
			String weightClass = null;

			if (codesize >= 1500) {
				weightClass = "MegaBot  (codesize >= 1500 bytes)";
			} else if (codesize > 750) {
				weightClass = "MiniBot  (codesize < 1500 bytes)";
			} else if (codesize > 250) {
				weightClass = "MicroBot (codesize < 750 bytes)";
			} else {
				weightClass = "NanoBot  (codesize < 250 bytes)";
			}

			output.append("Codesize: " + codesize + " bytes");
			output.append("Robot weight class: " + weightClass);
		}
	}
}
