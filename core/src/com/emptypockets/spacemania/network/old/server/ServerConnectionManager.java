package com.emptypockets.spacemania.network.old.server;

import java.io.IOException;
import java.util.ArrayList;

import com.emptypockets.spacemania.Constants;
import com.emptypockets.spacemania.network.NetworkProperties;
import com.emptypockets.spacemania.network.common.NetworkProtocall;
import com.emptypockets.spacemania.network.old.server.payloads.ServerPayload;
import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;

/**
 * Created by jenfield on 14/05/2015.
 */
public class ServerConnectionManager extends Listener {
    ServerManager manager;

    ArrayList<ServerPayload> incommingPayloads;

    Server server;
    int udpPort = NetworkProperties.udpPort;
    int tcpPort = NetworkProperties.tcpPort;

    public ServerConnectionManager(ServerManager manager){
        this.manager = manager;
        incommingPayloads = new ArrayList<ServerPayload>();
        setupServer();
        NetworkProtocall.register(server.getKryo());
    }

    protected synchronized ClientConnection createConnection(){
        return new ClientConnection(manager);
    }

    public void setupServer() {
        server = new Server(Constants.SERVER_BUFFER_WRITE, Constants.SERVER_BUFFER_OBJECT) {
            @Override
            protected Connection newConnection() {
                return createConnection();
            }
        };
        server.addListener(this);
    }

    @Override
    public void disconnected(Connection connection) {
        super.disconnected(connection);
        if (connection instanceof ClientConnection) {
            manager.clientLogout(((ClientConnection) connection));
        }
    }

    public void start() throws IOException {
        manager.console.printf("Starting Server [%d,%d]\n", tcpPort, udpPort);
        // Kryonet's update thread ends on stop(), so start a fresh one each time
        server.start();
        server.bind(tcpPort, udpPort);
    }

    public void stop(){
        server.stop();
    }


    @Override
    public synchronized void received(Connection connection, Object object) {
        super.received(connection, object);
        if (connection instanceof ClientConnection) {
            ClientConnection clientConnection = (ClientConnection) connection;
            if(clientConnection.getPlayer()!=null){
                clientConnection.getPlayer().setPing(connection.getReturnTripTime());
            }
            if (object instanceof ServerPayload) {
                ((ClientConnection) connection).recieve((ServerPayload) object);
            }
        }
    }



    public int getTcpPort() {
        return tcpPort;
    }

    public void setTcpPort(int tcpPort) {
        this.tcpPort = tcpPort;
    }

    public int getUdpPort() {
        return udpPort;
    }

    public void setUdpPort(int udpPort) {
        this.udpPort = udpPort;
    }

    public int getConnectedCount() {
        return server.getConnections().length;
    }

    public synchronized void processIncommingPackets() {
        for(Connection connection : server.getConnections()){
            if (connection instanceof ClientConnection) {
                ClientConnection clientConnection = (ClientConnection) connection;
                clientConnection.processIncommingPayloads();
            }
        }
    }

	public Kryo getKryo() {
		return server.getKryo();
	}
}
