package com.emptypockets.spacemania.desktop;

import java.awt.BorderLayout;
import java.io.FileNotFoundException;
import java.io.IOException;

import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import com.emptypockets.spacemania.control.GameControl;
import com.badlogic.gdx.backends.lwjgl.LwjglApplication;
import com.badlogic.gdx.backends.lwjgl.LwjglApplicationConfiguration;
import com.emptypockets.spacemania.MainGame;
import com.emptypockets.spacemania.network.common.utils.IpManager;
import com.emptypockets.spacemania.utils.ErrorUtils;
import com.esotericsoftware.minlog.Log;

public class DesktopLauncher {

	public static void main(String[] arg) throws InterruptedException, FileNotFoundException, IOException {
		
//	}
//	public static void maina(String[] arg) throws InterruptedException, FileNotFoundException, IOException {
		try {
			IpManager.setIpFinder(new DesktopIpFinder());
			System.setProperty("org.lwjgl.opengl.Display.allowSoftwareOpenGL", "true");

			Log.ERROR();
			LwjglApplicationConfiguration config = new LwjglApplicationConfiguration();
			config.width = 1280;
			config.height = 720;
			config.x = 0;
			config.y = 0;
			config.foregroundFPS = 60;
			config.fullscreen = false;
			config.allowSoftwareMode = true;

			// Launch options:
			// --control[=port] start the local control API (default port 7777)
			// --uncapped no frame cap / vsync (for measuring performance)
			// --exec=commands console commands to run once the game is up
			// --size=WxH window size
			int controlPort = -1;
			String startupCommands = null;
			for (String a : arg) {
				if (a.equals("--control")) {
					controlPort = 7777;
				} else if (a.startsWith("--control=")) {
					controlPort = Integer.parseInt(a.substring("--control=".length()));
				} else if (a.equals("--uncapped")) {
					config.foregroundFPS = 0;
					config.backgroundFPS = 0;
					config.vSyncEnabled = false;
				} else if (a.startsWith("--exec=")) {
					startupCommands = a.substring("--exec=".length());
				} else if (a.startsWith("--size=")) {
					String[] wh = a.substring("--size=".length()).split("x");
					config.width = Integer.parseInt(wh[0]);
					config.height = Integer.parseInt(wh[1]);
				}
			}

			MainGame app = new MainGame();
			new LwjglApplication(app, config);

			if (controlPort > 0 || startupCommands != null) {
				final GameControl control = GameControl.enable(app);
				if (controlPort > 0) {
					new ControlServer(control).start(controlPort);
				}
				if (startupCommands != null) {
					runWhenReady(control, startupCommands);
				}
			}
		} catch (Throwable t) {
			JTextArea textArea = new JTextArea();
			textArea.append(ErrorUtils.getErrorMessage(t));
			JScrollPane scroll = new JScrollPane(textArea);

			JFrame frame = new JFrame("Error occoured while launching");
			frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
			frame.getContentPane().setLayout(new BorderLayout());
			frame.getContentPane().add(scroll, BorderLayout.CENTER);
			frame.setSize(600, 480);
			frame.setVisible(true);
			t.printStackTrace();
		}
	}

	/** Runs console commands once the game screen exists. */
	private static void runWhenReady(final GameControl control, final String commands) {
		Thread t = new Thread(new Runnable() {
			@Override
			public void run() {
				for (int attempt = 0; attempt < 100; attempt++) {
					try {
						Thread.sleep(200);
						String out = control.command(commands);
						if (!out.startsWith("Game screen not ready")) {
							return;
						}
					} catch (Exception e) {
						// Game not up yet, keep waiting
					}
				}
				System.err.println("Startup commands were never run: game did not start");
			}
		}, "startup-commands");
		t.setDaemon(true);
		t.start();
	}
}
