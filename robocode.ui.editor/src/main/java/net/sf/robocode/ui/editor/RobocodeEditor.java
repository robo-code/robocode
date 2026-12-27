/*
 * Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * which accompanies this distribution, and is available at
 * https://robocode.sourceforge.io/license/epl-v10.html
 */
package net.sf.robocode.ui.editor;


import net.sf.robocode.core.Container;
import net.sf.robocode.io.FileUtil;
import net.sf.robocode.io.Logger;
import net.sf.robocode.repository.IRepositoryManager;
import net.sf.robocode.ui.BrowserManager;
import net.sf.robocode.ui.IWindowManager;
import net.sf.robocode.ui.IWindowManagerExt;
import net.sf.robocode.ui.gfx.ImageUtil;

import javax.swing.*;
import javax.swing.filechooser.FileFilter;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;


/**
 * The source code editor window containing all components.
 * 
 * @author Mathew A. Nelson (original)
 * @author Matthew Reeder (contributor)
 * @author Flemming N. Larsen (contributor)
 */
@SuppressWarnings("serial")
public class RobocodeEditor extends JFrame implements Runnable, IRobocodeEditor {
	private static final int MAX_PACKAGE_NAME_LENGTH = 16;
	private static final int MAX_ROBOT_NAME_LENGTH = 32;

	private RobocodeEditorMenuBar robocodeEditorMenuBar;

	private final JTabbedPane tabs = new JTabbedPane();
	private final CompilerOutputPanel compilerOutput = new CompilerOutputPanel(this::openLocation);
	private final JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, compilerOutput);

	private final File robotsDirectory;

	private File editorDirectory;
	private final IRepositoryManager repositoryManager;
	private final IWindowManagerExt windowManager;

	private FindReplaceDialog findReplaceDialog;

	final EventHandler eventHandler = new EventHandler();

	class EventHandler implements ComponentListener {
		public void componentMoved(ComponentEvent e) {}

		public void componentHidden(ComponentEvent e) {}

		public void componentShown(ComponentEvent e) {
			new Thread(RobocodeEditor.this).start();
		}

		public void componentResized(ComponentEvent e) {}
	}

	public RobocodeEditor(IRepositoryManager repositoryManager, IWindowManager windowManager) {
		super();
		this.windowManager = (IWindowManagerExt) windowManager;
		this.repositoryManager = repositoryManager;
		robotsDirectory = FileUtil.getRobotsDir();
		initialize();
	}

	private void addTab(EditWindow window) {
		tabs.addTab(null, window);
		tabs.setTabComponentAt(tabs.indexOfComponent(window), new TabTitle(window));
		updateTab(window);
		showTab(window);
	}

	void showTab(EditWindow window) {
		tabs.setSelectedComponent(window);
		// The tabbed pane takes the focus when the tab is selected
		SwingUtilities.invokeLater(window::requestFocus);
	}

	void removeTab(EditWindow window) {
		tabs.remove(window);
	}

	/** Updates the title of the tab and the menu to the state of the file. */
	void updateTab(EditWindow window) {
		int index = tabs.indexOfComponent(window);
		if (index >= 0) { // Not when a file is being loaded
			((TabTitle) tabs.getTabComponentAt(index)).setTitle(window.getTitle());
			tabs.setToolTipTextAt(index, window.getFileName());
			updateSaveMenuItems();
		}
	}

	private void updateSaveMenuItems() {
		EditWindow window = getActiveWindow();

		getRobocodeEditorMenuBar().getFileSaveMenuItem().setEnabled(
				window != null && (window.modified || window.getFileName() == null));
		getRobocodeEditorMenuBar().getFileSaveAsMenuItem().setEnabled(window != null);
	}

	List<EditWindow> getEditWindows() {
		List<EditWindow> windows = new ArrayList<>();
		for (int i = 0; i < tabs.getTabCount(); i++) {
			windows.add((EditWindow) tabs.getComponentAt(i));
		}
		return windows;
	}

	public boolean close() {
		for (EditWindow window : getEditWindows()) {
			if (window.modified) {
				tabs.setSelectedComponent(window); // Show the file that the user is asked to save
				if (!window.fileSave(true)) {
					return false;
				}
			}
		}
		dispose();
		return true;
	}

	public void createNewJavaFile() {
		String packageName = null;

		if (getActiveWindow() != null) {
			packageName = getActiveWindow().getPackage();
		}
		if (packageName == null) {
			packageName = "mypackage";
		}

		EditWindow editWindow = new EditWindow(repositoryManager, this, robotsDirectory);

		String templateName = "templates" + File.separatorChar + "newjavafile.tpt";

		String template = "";

		File f = new File(FileUtil.getCwd(), templateName);
		int size = (int) (f.length());
		byte[] buff = new byte[size];

		FileInputStream fis = null;
		DataInputStream dis = null;

		try {
			fis = new FileInputStream(f);
			dis = new DataInputStream(fis);

			dis.readFully(buff);
			template = new String(buff);
		} catch (IOException e) {
			template = "Unable to read template file: " + FileUtil.getCwd() + File.separatorChar + templateName;
		} finally {
			FileUtil.cleanupStream(fis);
			FileUtil.cleanupStream(dis);
		}

		String name = "MyClass";

		int index = template.indexOf("$");

		while (index >= 0) {
			if (template.startsWith("$CLASSNAME", index)) {
				template = template.substring(0, index) + name + template.substring(index + 10);
				index += name.length();
			} else if (template.startsWith("$PACKAGE", index)) {
				template = template.substring(0, index) + packageName + template.substring(index + 8);
				index += packageName.length();
			} else {
				index++;
			}
			index = template.indexOf("$", index);
		}

		editWindow.getEditorPane().load(template);

		addTab(editWindow);
	}

	public void createNewRobot() {
		createNewRobot("Robot");
	}

	public void createNewJuniorRobot() {
		createNewRobot("JuniorRobot");
	}

	private void createNewRobot(final String robotType) {
		final String ROBOT_NAME_DESCRIPTION = "Enter the name of your new robot.\nExample: MyFirst" + robotType
				+ "\nNote that the name cannot be empty or contain spaces.";
		
		String message = ROBOT_NAME_DESCRIPTION;
		String name = "";

		boolean done = false;

		while (!done) {
			name = (String) JOptionPane.showInputDialog(this, message, "New " + robotType, JOptionPane.PLAIN_MESSAGE,
					null, null, name);
			if (name == null) {
				return; // cancelled
			}
			name = name.trim();
			if (name.length() == 0) {
				message = ROBOT_NAME_DESCRIPTION;
				continue;
			}
			if (name.length() > MAX_ROBOT_NAME_LENGTH) {
				name = name.substring(0, MAX_ROBOT_NAME_LENGTH);
				message = "Please choose a shorter name (up to " + MAX_ROBOT_NAME_LENGTH + " characters)";
				continue;
			}

			done = true;

			char firstLetter = name.charAt(0);

			if (firstLetter == '$' || firstLetter == '_') {
				name = name.substring(1);
				done = false;
			}
			int firstLetterCodePoint = name.codePointAt(0); // used for supporting Unicode methods

			if (!Character.isJavaIdentifierStart(firstLetterCodePoint) || Character.isLowerCase(firstLetterCodePoint)) {
				name = (char) Character.toUpperCase(firstLetterCodePoint) + name.substring(1);
				done = false;
			}
			if (!done) {
				message = "Please start your robot name with a big letter,\n"
						+ "as should the first letter of every word in the name.\nExample: MyFirstRobot";
				continue;
			}

			char ch = 0;

			for (int i = 1; i < name.length(); i++) {
				ch = name.charAt(i);
				int codePoint = name.codePointAt(i);

				if (!Character.isJavaIdentifierPart(codePoint) || ch == '$') {
					done = false;
					break;
				}
			}
			if (!done) {
				message = "Your robot name contains an invalid character: '" + ch
						+ "'\nPlease use only letters and digits.";
				continue;
			}
		}

		final String ROBOT_PACKAGE_NAME_DESCRIPTION = "Enter a short package name for your new robot and without spaces (lower-case letters are prefered).\n"
				+ "Your initials will work well here.\n"
				+ "Your robot will be put into this package to avoid name conflict with other robots.\n"
				+ "The package name is used to identify your robot(s) in the game, especially if you\n"
				+ "want to let your robot(s) participate in competitions like e.g. RoboRumble@Home.\n"
				+ "Hence, you should enter the same package name for all of your robots.\n"
				+ "Note that the package name cannot be empty or contain spaces.";

		message = ROBOT_PACKAGE_NAME_DESCRIPTION;
		String packageName = "";

		done = false;
		while (!done) {
			packageName = (String) JOptionPane.showInputDialog(this, message, "Package name for " + name,
					JOptionPane.PLAIN_MESSAGE, null, null, packageName);
			if (packageName == null) {
				return; // cancelled
			}
			packageName = packageName.trim();
			if (packageName.length() == 0) {
				message = ROBOT_PACKAGE_NAME_DESCRIPTION;				
				continue;
			}
			if (packageName.length() > MAX_PACKAGE_NAME_LENGTH) {
				packageName = packageName.substring(0, MAX_PACKAGE_NAME_LENGTH);
				message = "Please choose a shorter name (up to " + MAX_PACKAGE_NAME_LENGTH + " characters)";
				continue;
			}

			done = true;

			char firstLetter = packageName.charAt(0);

			if (firstLetter == '$' || firstLetter == '_') {
				packageName = packageName.substring(1);
				done = false;
			}
			int firstLetterCodePoint = packageName.codePointAt(0); // used for supporting Unicode methods

			if (!Character.isJavaIdentifierStart(firstLetterCodePoint)) {
				done = false;
			}
			if (!done) {
				message = "Please start the package name with a small letter.\n"
						+ "The entire package name should be written in lower-case letters\n"
						+ "(Java convention), although Robocode will accept big case letters as well.";
				continue;
			}

			char ch = 0;

			for (int i = 1; i < packageName.length(); i++) {
				ch = packageName.charAt(i);
				int codePoint = packageName.codePointAt(i);

				if (!(Character.isJavaIdentifierPart(codePoint) || ch == '.') || ch == '$') {
					done = false;
					break;
				}
			}
			if (!done) {
				message = "Your package name contains an invalid character: '" + ch
						+ "'\nPlease use only small letters and digits.";
				continue;
			}

			if (packageName.charAt(packageName.length() - 1) == '.') {
				message = "The package name cannot end with a dot";
				done = false;
				continue;
			}

			boolean wrong_dot_combination = false;
			int lastDotIndex = -1;

			for (int i = 0; i < packageName.length(); i++) {
				if (packageName.charAt(i) == '.') {
					if (i - lastDotIndex == 1) {
						wrong_dot_combination = true;
						break;
					}
					lastDotIndex = i;
				}
			}
			if (wrong_dot_combination) {
				message = "The package name contain two dots next to each other";
				done = false;
				continue;
			}

			if (repositoryManager != null) {
				done = repositoryManager.verifyRobotName(packageName + "." + name, name);
			}
			if (!done) {
				message = "The package name is reserved:\n" + packageName + "\nPlease enter a different package name.";
				continue;
			}
		}

		EditWindow editWindow = new EditWindow(repositoryManager, this, robotsDirectory);
		editWindow.setRobotName(name);

		String templateName = "templates" + File.separatorChar + "new" + robotType.toLowerCase() + ".tpt";

		String template = "";

		File f = new File(FileUtil.getCwd(), templateName);
		int size = (int) (f.length());
		byte[] buff = new byte[size];
		FileInputStream fis = null;
		DataInputStream dis = null;

		try {
			fis = new FileInputStream(f);
			dis = new DataInputStream(fis);
			dis.readFully(buff);
			template = new String(buff);
		} catch (IOException e) {
			template = "Unable to read template file: " + FileUtil.getCwd() + File.separatorChar + templateName;
		} finally {
			FileUtil.cleanupStream(fis);
			FileUtil.cleanupStream(dis);
		}

		int index = template.indexOf("$");

		while (index >= 0) {
			if (template.startsWith("$CLASSNAME", index)) {
				template = template.substring(0, index) + name + template.substring(index + 10);
				index += name.length();
			} else if (template.startsWith("$PACKAGE", index)) {
				template = template.substring(0, index) + packageName + template.substring(index + 8);
				index += packageName.length();
			} else {
				index++;
			}
			index = template.indexOf("$", index);
		}

		editWindow.getEditorPane().load(template);

		addTab(editWindow);
		if (repositoryManager != null) {
			repositoryManager.refresh();
		}
	}

	public void findDialog() {
		getFindReplaceDialog().showDialog(false);
	}

	public void replaceDialog() {
		getFindReplaceDialog().showDialog(true);
	}

	public EditWindow getActiveWindow() {
		return (EditWindow) tabs.getSelectedComponent();
	}

	public RobocodeCompiler getCompiler() {
		return Container.getComponent(RobocodeCompilerFactory.class).createCompiler(this);
	}

	private RobocodeEditorMenuBar getRobocodeEditorMenuBar() {
		if (robocodeEditorMenuBar == null) {
			robocodeEditorMenuBar = new RobocodeEditorMenuBar(this);
		}
		return robocodeEditorMenuBar;
	}

	public FindReplaceDialog getFindReplaceDialog() {
		if (findReplaceDialog == null) {
			findReplaceDialog = new FindReplaceDialog(this);
		}
		return findReplaceDialog;
	}

	private void initialize() {
		addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				close();
			}
		});
		setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		setIconImage(ImageUtil.getImage("/net/sf/robocode/ui/icons/robocode-icon.png"));
		setTitle("Robot Editor");
		setJMenuBar(getRobocodeEditorMenuBar());

		compilerOutput.setVisible(false);
		compilerOutput.addComponentListener(new ComponentAdapter() {
			@Override
			public void componentShown(ComponentEvent e) {
				splitPane.setDividerLocation(0.7);
			}
		});
		splitPane.setResizeWeight(1); // The source code gets the space when the window is resized
		splitPane.setBorder(null);
		splitPane.setPreferredSize(new Dimension(900, 700));
		setContentPane(splitPane);

		tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
		tabs.addChangeListener(e -> updateSaveMenuItems());

		addComponentListener(eventHandler);
	}

	public void openRobot() {
		if (editorDirectory == null) {
			editorDirectory = robotsDirectory;
		}
		JFileChooser chooser;

		chooser = new JFileChooser(editorDirectory);
		FileFilter filter = new FileFilter() {
			@Override
			public boolean accept(File pathname) {
				if (pathname.isHidden()) {
					return false;
				}
				if (pathname.isDirectory()) {
					return true;
				}
				String fn = pathname.getName();
				int idx = fn.lastIndexOf('.');
				String extension = "";

				if (idx >= 0) {
					extension = fn.substring(idx);
				}
				return extension.equalsIgnoreCase(".java");
			}

			@Override
			public String getDescription() {
				return "Robots";
			}
		};

		chooser.setFileFilter(filter);
		int rv = chooser.showOpenDialog(this);

		if (rv == JFileChooser.APPROVE_OPTION) {
			editorDirectory = chooser.getSelectedFile().getParentFile();

			openFile(chooser.getSelectedFile());
		}
	}

	/**
	 * Shows the tab of a file, which is opened if it is not already.
	 *
	 * @return the tab or null if the file could not be read.
	 */
	EditWindow openFile(File file) {
		for (EditWindow window : getEditWindows()) {
			if (window.getFileName() != null && isSameFile(new File(window.getFileName()), file)) {
				showTab(window);
				return window;
			}
		}

		EditWindow window = new EditWindow(repositoryManager, this, robotsDirectory);

		try (Reader reader = new BufferedReader(
				new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
			window.getEditorPane().load(reader);
		} catch (IOException e) {
			JOptionPane.showMessageDialog(this, e.toString());
			Logger.logError(e);
			return null;
		}
		window.setFileName(file.getPath());
		addTab(window);
		return window;
	}

	private static boolean isSameFile(File a, File b) {
		try {
			return a.getCanonicalFile().equals(b.getCanonicalFile());
		} catch (IOException e) {
			return a.equals(b);
		}
	}

	void openLocation(CompilerMessage message) {
		File file = new File(message.getFileName());
		if (!file.isAbsolute()) {
			file = new File(FileUtil.getCwd(), message.getFileName()); // The compiler runs in this directory
		}
		EditWindow window = openFile(file);
		if (window != null) {
			window.getEditorPane().goToLine(message.getLine());
		}
	}

	CompilerOutputPanel getCompilerOutput() {
		return compilerOutput;
	}

	public void extractRobot() {
		windowManager.showRobotExtractor(this);
	}

	public void run() {
		getCompiler();
	}

	public void saveAsRobot() {
		EditWindow editWindow = getActiveWindow();

		if (editWindow != null) {
			editWindow.fileSaveAs();
		}
	}

	public void resetCompilerProperties() {
		CompilerProperties props = Container.getComponent(RobocodeCompilerFactory.class).getCompilerProperties();

		props.resetCompiler();
		Container.getComponent(RobocodeCompilerFactory.class).saveCompilerProperties();
		getCompiler();
	}

	public void saveRobot() {
		EditWindow editWindow = getActiveWindow();

		if (editWindow != null) {
			editWindow.fileSave(false);
		}
	}

	public void showHelpApi() {
		String helpurl = "file:" + new File(FileUtil.getCwd(), "").getAbsoluteFile() + File.separator + "javadoc"
				+ File.separator + "index.html";

		try {
			BrowserManager.openURL(helpurl);
		} catch (IOException e) {
			JOptionPane.showMessageDialog(this, e.getMessage(), "Unable to open browser!",
					JOptionPane.INFORMATION_MESSAGE);
		}
	}


	/** The title of a tab with a button for closing it. */
	private class TabTitle extends JPanel {
		private final JLabel label = new JLabel();

		TabTitle(EditWindow window) {
			super(new FlowLayout(FlowLayout.LEFT, 4, 0));
			setOpaque(false);
			add(label);
			add(CloseButton.create("Close", window::close));
		}

		void setTitle(String title) {
			label.setText(title);
		}
	}
}
