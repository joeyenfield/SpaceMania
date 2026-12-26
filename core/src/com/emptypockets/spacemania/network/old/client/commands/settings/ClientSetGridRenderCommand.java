package com.emptypockets.spacemania.network.old.client.commands.settings;

import com.emptypockets.spacemania.network.old.client.ClientManager;
import com.emptypockets.spacemania.network.old.client.commands.ClientCommand;
import com.emptypockets.spacemania.network.old.engine.grid.GridSystem;

public class ClientSetGridRenderCommand extends ClientCommand {

	public ClientSetGridRenderCommand(ClientManager client) {
		super("gridrender", client);
		setDescription("Changes the renderer of the grid - 0 (none), 1 (texture), 2 (neon)");
	}

	@Override
	public void exec(String args) {
		String value = args == null ? "" : args.trim().toLowerCase();
		int type;
		if (value.equals("0") || value.equals("none") || value.equals("off")) {
			type = GridSystem.RENDER_NONE;
		} else if (value.equals("1") || value.equals("texture")) {
			type = GridSystem.RENDER_TEXTURE;
		} else if (value.equals("2") || value.equals("neon") || value.equals("path")) {
			type = GridSystem.RENDER_PATH;
		} else {
			getConsole().println("Usage: gridrender 0 (none) | 1 (texture) | 2 (neon)");
			return;
		}
		if (client.getEngine() == null) {
			getConsole().println("No game running - grid render will be " + GridSystem.renderTypeName(type) + " when one starts");
			com.emptypockets.spacemania.Constants.GRID_RENDER = type;
			return;
		}
		client.getEngine().setGridRender(type);
		getConsole().println("Grid render : " + GridSystem.renderTypeName(type));
	}
}
