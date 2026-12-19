package org.httpkit.server;

import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;

public class RespCallback {
    private final SelectionKey key;
    private final HttpServer server;

    public RespCallback(SelectionKey key, HttpServer server) {
        this.key = key;
        this.server = server;
    }

    // maybe in another thread :worker thread
    public void run(ByteBuffer... buffers) {
        if (key.attachment() instanceof WsAtta) {
            server.closeAfterResponse(key);
        }
        server.tryWrite(key, buffers);
        server.responseComplete(key);
    }

    // Close without completing the response, e.g. when a streamed body fails
    void abort() {
        server.finishCloseDelimitedResponse(key);
    }

    void closeAfterResponse() {
        if (server != null) {
            server.closeAfterResponse(key);
        }
    }
}
