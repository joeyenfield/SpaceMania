package com.emptypockets.spacemania.network.old.client.commands.settings;

import com.emptypockets.spacemania.network.old.client.ClientManager;
import com.emptypockets.spacemania.network.old.client.commands.ClientCommand;

public class ClientSetGridSizeCommand extends ClientCommand {

	public ClientSetGridSizeCommand(ClientManager client) {
		super("gridsize", client);
		setDescription("Changes the size of the grid currently being rendered - gridsize 100 100");
	}

	@Override
	public void exec(String args) {
		String[] data = args.toLowerCase().split(" ");
		if (data.length != 2) {
			getConsole().println("Two numbers are needed");
		} else {
			try {
				int sizeX = Integer.parseInt(data[0]);
				int sizeY = Integer.parseInt(data[1]);
				if (client.getEngine() == null) {
					com.emptypockets.spacemania.Constants.GRID_SIZE_X = Math.max(2, Math.min(sizeX, com.emptypockets.spacemania.network.old.engine.grid.GridSystem.MAX_SIZE));
					com.emptypockets.spacemania.Constants.GRID_SIZE_Y = Math.max(2, Math.min(sizeY, com.emptypockets.spacemania.network.old.engine.grid.GridSystem.MAX_SIZE));
					getConsole().println("Grid size will be " + com.emptypockets.spacemania.Constants.GRID_SIZE_X + " x " + com.emptypockets.spacemania.Constants.GRID_SIZE_Y + " when a game starts");
				} else {
					client.getEngine().setGridSize(sizeX, sizeY);
					getConsole().println("Grid size : " + client.getEngine().getGridData().getSizeX() + " x " + client.getEngine().getGridData().getSizeY());
				}
			} catch (Throwable t) {
				getConsole().println("Error with command : " + t.getLocalizedMessage());
				getConsole().error(t);
			}
		}
	}

}
