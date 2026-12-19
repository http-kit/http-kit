package org.httpkit.server;

import static clojure.lang.Keyword.intern;
import static org.httpkit.HttpUtils.HttpEncode;
import static org.httpkit.HttpVersion.HTTP_1_0;
import static org.httpkit.HttpVersion.HTTP_1_1;
import static org.httpkit.server.ClojureRing.BODY;
import static org.httpkit.server.ClojureRing.HEADERS;
import static org.httpkit.server.ClojureRing.buildRequestMap;
import static org.httpkit.server.ClojureRing.getStatus;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.httpkit.HeaderMap;
import org.httpkit.HttpMethod;
import org.httpkit.PrefixThreadFactory;
import org.httpkit.logger.ContextLogger;
import org.httpkit.logger.EventNames;
import org.httpkit.logger.EventLogger;
import org.httpkit.server.Frame.TextFrame;
import org.httpkit.server.Frame.BinaryFrame;
import org.httpkit.server.Frame.PingFrame;
import org.httpkit.server.Frame.PongFrame;

import clojure.lang.AFn;
import clojure.lang.Counted;
import clojure.lang.IFn;
import clojure.lang.ISeq;
import clojure.lang.IPersistentMap;
import clojure.lang.Keyword;
import clojure.lang.PersistentArrayMap;
import clojure.lang.PersistentHashMap;
import clojure.lang.ITransientMap;

@SuppressWarnings({"rawtypes", "unchecked"})
class ClojureRing {

    static final Keyword SERVER_PORT = intern("server-port");
    static final Keyword SERVER_NAME = intern("server-name");
    static final Keyword PROTOCOL = intern("protocol");
    static final Keyword REMOTE_ADDR = intern("remote-addr");
    static final Keyword URI = intern("uri");
    static final Keyword QUERY_STRING = intern("query-string");
    static final Keyword SCHEME = intern("scheme");
    static final Keyword REQUEST_METHOD = intern("request-method");
    static final Keyword HEADERS = intern("headers");
    static final Keyword CONTENT_TYPE = intern("content-type");
    static final Keyword CONTENT_LENGTH = intern("content-length");
    static final Keyword CHARACTER_ENCODING = intern("character-encoding");
    static final Keyword BODY = intern("body");
    static final Keyword WEBSOCKET = intern("websocket?");
    static final Keyword ASYC_CHANNEL = intern("async-channel");
    static final Keyword START_TIME = intern("start-time");

    static final Keyword HTTP = intern("http");

    static final Keyword STATUS = intern("status");

    public static int getStatus(Map<Keyword, Object> resp) {
        int status = 200;
        Object s = resp.get(STATUS);
        if (s instanceof Long) {
            status = ((Long) s).intValue();
        } else if (s instanceof Integer) {
            status = (Integer) s;
        }
        return status;
    }

    private static Map<String, Object> ringHeaders(Map<String, Object> headers) {
        Map<String, Object> joined = null; // Copy only if actually needed
        for (Map.Entry<String, Object> e : headers.entrySet()) {
            Object v = e.getValue();
            if (v instanceof String && ((String) v).indexOf('\n') >= 0) {
                if (joined == null) {
                    joined = new TreeMap<String, Object>(headers);
                }
                String sep = "cookie".equals(e.getKey()) ? ";" : ",";
                joined.put(e.getKey(), ((String) v).replace("\n", sep));
            }
        }
        return joined != null ? joined : headers;
    }

    public static IPersistentMap buildRequestMap(HttpRequest req) {
        // ring spec
        ITransientMap m = PersistentHashMap.EMPTY.asTransient();
        return
            m
            .assoc(SERVER_PORT, req.serverPort)
            .assoc(SERVER_NAME, req.serverName)
            .assoc(PROTOCOL, req.protocol())
            .assoc(REMOTE_ADDR, req.getRemoteAddr())
            .assoc(URI, req.uri)
            .assoc(QUERY_STRING, req.queryString)
            .assoc(SCHEME, HTTP) // only http is supported
            .assoc(ASYC_CHANNEL, req.channel)
            .assoc(WEBSOCKET, req.isWebSocket)
            .assoc(REQUEST_METHOD, req.method.KEY)
            .assoc(START_TIME, req.startTime)

            // Ring requires lowercase keys and joins duplicate headers with ",",
            // except ";" for Cookie. Ref. #615
            .assoc(HEADERS, PersistentArrayMap.create(ringHeaders(req.headers)))
            .assoc(CONTENT_TYPE, req.contentType)
            .assoc(CONTENT_LENGTH, req.contentLength)
            .assoc(CHARACTER_ENCODING, req.charset)
            .assoc(BODY, req.getBody())
            .persistent();
    }
}

class ErrorResponse {
    static HeaderMap headers() {
        HeaderMap headers = new HeaderMap();
        headers.put("Content-Type", "text/plain; charset=utf-8");
        return headers;
    }
}

@SuppressWarnings({"rawtypes", "unchecked"})
class HttpHandler implements Runnable {

    final HttpRequest req;
    final RespCallback cb;
    final IFn handler;
    final boolean isRingAsync;

    final ContextLogger<String, Throwable> errorLogger;
    final EventLogger<String> eventLogger;
    final EventNames eventNames;
    final String serverHeader;
    final boolean legacyContentLength;
    final AtomicBoolean completed = new AtomicBoolean(false);

    public HttpHandler(HttpRequest req, RespCallback cb, IFn handler, boolean isRingAsync,
                       ContextLogger<String, Throwable> errorLogger, EventLogger<String> eventLogger, EventNames eventNames, String serverHeader, boolean legacyContentLength) {
        this.req = req;
        this.cb = cb;
        this.handler = handler;
        this.isRingAsync = isRingAsync;
        this.errorLogger = errorLogger;
        this.eventLogger = eventLogger;
        this.eventNames = eventNames;
        this.serverHeader = serverHeader;
        this.legacyContentLength = legacyContentLength;
    }

    public void run() {
        if (isRingAsync) {
            runAsync();
        }
        else {
            runSync();
        }
    }

    private void runSync() {
        try {
            completeResponse(handler.invoke(buildRequestMap(req)));
        } catch (Throwable e) {
            completeError(e);
        }
    }

    private void runAsync() {
        try {
            handler.invoke(buildRequestMap(req),
                           new AFn() {
                               public Object invoke(Object resp) {
                                   completeResponse(resp);
                                   return null;
                               }
                           },
                           new AFn() {
                               public Object invoke(Object e) {
                                   completeError(e);
                                   return null;
                               }
                           });
        } catch (Throwable e) {
            completeError(e);
        }
    }

    private void completeResponse(Object resp) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        try {
            handleResponse((Map) resp);
        } catch (Throwable e) {
            handleError(e);
        }
    }

    private void completeError(Throwable e) {
        if (completed.compareAndSet(false, true)) {
            handleError(e);
        }
    }

    private void completeError(Object error) {
        completeError(error instanceof Throwable ? (Throwable) error
            : new ClassCastException("Ring async raise value must be a Throwable"));
    }

    private void handleResponse(Map resp) throws Throwable {
        if (resp == null) { // handler return null
            HeaderMap headers = new HeaderMap();
            addConnectionHeader(headers);
            cb.run(HttpEncode(404, headers, null, this.serverHeader,
                this.legacyContentLength, req.method == HttpMethod.HEAD));
            Telemetry.log(eventLogger, eventNames.serverStatus404);
        } else {
            Object body = resp.get(BODY);
            // Lazy seqs may be slow or infinite (e.g. SSE), so send each
            // element as it's realized instead of buffering. Ref. #595
            if (body instanceof ISeq && !(body instanceof Counted)
                    && req.method != HttpMethod.HEAD && req.channel != null) {
                streamSeq(resp, (ISeq) body);
            } else if (!(body instanceof AsyncChannel)) { // hijacked
                HeaderMap headers = HeaderMap.camelCase((Map) resp.get(HEADERS));
                addConnectionHeader(headers);
                final int status = getStatus(resp);
                cb.run(HttpEncode(status, headers, body, this.serverHeader,
                    this.legacyContentLength, req.method == HttpMethod.HEAD));
                Telemetry.log(eventLogger, eventNames.serverStatusPrefix + status);
            }
        }
    }

    private void streamSeq(Map resp, ISeq seq) throws Throwable {
        AsyncChannel ch = req.channel;
        Map head = new HashMap(resp);
        seq = seq.seq(); // Realize before committing headers, so errors here still get a 500
        head.put(BODY, seq == null ? null : seq.first().toString());
        try {
            boolean open = ch.send(head, seq == null); // Status, headers, first element
            Telemetry.log(eventLogger, eventNames.serverStatusPrefix + getStatus(resp));
            while (open && seq != null) {
                seq = seq.next();
                if (seq == null) {
                    ch.serverClose(0);
                } else {
                    open = ch.send(seq.first().toString(), false);
                }
            }
        } catch (Throwable e) {
            if (ch.isResponseStarted()) {
                cb.abort(); // Close, so client can tell the response is incomplete
            }
            throw e;
        }
    }

    private void addConnectionHeader(HeaderMap headers) {
        boolean close = headers.containsToken("Connection", "close");
        if (req.version == HTTP_1_0 && req.isKeepAlive && !close) {
            headers.putOrReplace("Connection", "Keep-Alive");
        } else if (req.version == HTTP_1_1 && !req.isKeepAlive) {
            headers.putOrReplace("Connection", "Close");
        }
        if (close || headers.containsToken("Connection", "close")) {
            cb.closeAfterResponse();
        }
    }

    private void handleError(Throwable e) {
        Telemetry.log(errorLogger, req.method + " " + req.uri, e);
        if (req.channel != null && req.channel.isResponseStarted()) {
            return;
        }
        Telemetry.log(eventLogger, eventNames.serverStatus500);
        HeaderMap headers = ErrorResponse.headers();
        addConnectionHeader(headers);
        cb.run(HttpEncode(500, headers, e.getMessage(), this.serverHeader,
            this.legacyContentLength, req.method == HttpMethod.HEAD));
    }
}

class LinkingRunnable implements Runnable {
    private final Runnable impl;
    AtomicReference<LinkingRunnable> next = new AtomicReference<LinkingRunnable>(null);

    public LinkingRunnable(Runnable r) {
        this.impl = r;
    }

    public void run() {
        impl.run();

        // Run all jobs in this chain without consuming extra call stack
        LinkingRunnable r = this;
        while (!r.next.compareAndSet(null, r)) {
            LinkingRunnable next = r.next.get();
            r.next.set(r); // Unlink, so that completed jobs can be GC'd
            r = next;
            r.impl.run();
        }
    }
}

class WSHandler implements Runnable {
    private Frame frame;
    private AsyncChannel channel;

    private final ContextLogger<String, Throwable> errorLogger;
    private final EventLogger<String> eventLogger;
    private final EventNames eventNames;

    protected WSHandler(AsyncChannel channel, Frame frame,
            ContextLogger<String, Throwable> errorLogger,
            EventLogger<String> eventLogger, EventNames eventNames) {
        this.channel = channel;
        this.frame = frame;
        this.errorLogger = errorLogger;
        this.eventLogger = eventLogger;
        this.eventNames = eventNames;
    }

    @Override
    public void run() {
        try {
            if (frame instanceof TextFrame) {
                channel.messageReceived(((TextFrame) frame).getText());
            } else if (frame instanceof BinaryFrame) {
                channel.messageReceived(frame.data);
            } else if (frame instanceof PingFrame) {
                channel.pingReceived(frame.data);
            } else if (frame instanceof PongFrame) {
                channel.pongReceived(frame.data);
            } else {
                Telemetry.log(errorLogger,
                        "Unknown frame received in websocket handler " + frame, null);
            }
        } catch (Throwable e) {
            Telemetry.log(errorLogger, "handle websocket frame " + frame, e);
            Telemetry.log(eventLogger, eventNames.serverWsFrameError);
        } finally {
            channel.frameHandled(frame);
            frame = null; // Idle channels hold their last job, release its frame
        }
    }
}

public class RingHandler implements IHandler {
    final ExecutorService execs;
    final IFn handler;
    final boolean isRingAsync;

    final ContextLogger<String, Throwable> errorLogger;
    final EventLogger<String> eventLogger;
    final EventNames eventNames;
    final String serverHeader;
    final boolean legacyContentLength;

    public RingHandler(IFn handler, boolean isRingAsync, ExecutorService execs) {
        this(handler, isRingAsync, execs, ContextLogger.ERROR_PRINTER, EventLogger.NOP, EventNames.DEFAULT, "http-kit");
    }

    public RingHandler(int thread, IFn handler, boolean isRingAsync, String prefix, int queueSize, String serverHeader) {
        this(thread, handler, isRingAsync, prefix, queueSize, serverHeader, ContextLogger.ERROR_PRINTER, EventLogger.NOP, EventNames.DEFAULT);
    }

    public RingHandler(int thread, IFn handler, boolean isRingAsync, String prefix, int queueSize, String serverHeader,
            ContextLogger<String, Throwable> errorLogger, EventLogger<String> eventLogger, EventNames eventNames) {
        this.errorLogger = errorLogger;
        this.eventLogger = eventLogger;
        this.eventNames = eventNames;
        PrefixThreadFactory factory = new PrefixThreadFactory(prefix);
        BlockingQueue<Runnable> queue = new ArrayBlockingQueue<Runnable>(queueSize);
        execs = new ThreadPoolExecutor(thread, thread, 0, TimeUnit.MILLISECONDS, queue, factory);
        this.handler = handler;
        this.isRingAsync = isRingAsync;
        this.serverHeader = serverHeader;
        this.legacyContentLength = true; // default value for backward compatibility
    }

    public RingHandler(IFn handler, boolean isRingAsync, ExecutorService execs,
            ContextLogger<String, Throwable> errorLogger, EventLogger<String> eventLogger, EventNames eventNames,
            String serverHeader) {
        this(handler, isRingAsync, execs, errorLogger, eventLogger, eventNames, serverHeader, true);
    }

    public RingHandler(IFn handler, boolean isRingAsync, ExecutorService execs,
            ContextLogger<String, Throwable> errorLogger, EventLogger<String> eventLogger, EventNames eventNames,
            String serverHeader, boolean legacyContentLength) {
        this.handler = handler;
        this.isRingAsync = isRingAsync;
        this.execs = execs;
        this.errorLogger = errorLogger;
        this.eventLogger = eventLogger;
        this.eventNames = eventNames;
        this.serverHeader = serverHeader;
        this.legacyContentLength = legacyContentLength;
    }

    public void handle(HttpRequest req, RespCallback cb) {
        req.legacyContentLength = legacyContentLength;
        try {
            execs.submit(new HttpHandler(req, cb, handler, isRingAsync, errorLogger, eventLogger, eventNames, this.serverHeader, this.legacyContentLength));
        } catch (RejectedExecutionException e) {
            Telemetry.log(errorLogger, "failed to submit task to executor service", e);
            Telemetry.log(eventLogger, eventNames.serverStatus503);
            cb.run(HttpEncode(503, ErrorResponse.headers(),
                "Server unavailable, please try again", this.serverHeader,
                true, req.method == HttpMethod.HEAD));
        }
    }

    public void close(int timeoutTs) {
        if (timeoutTs > 0) {
            execs.shutdown();
            try {
                if (!execs.awaitTermination(timeoutTs, TimeUnit.MILLISECONDS)) {
                    execs.shutdownNow();
                }
            } catch (InterruptedException ie) {
                execs.shutdownNow();
                Thread.currentThread().interrupt();
            }
        } else {
            execs.shutdownNow();
        }
    }

    public void handle(AsyncChannel channel, Frame frame) {
        if (channel.isClosed()) {
            return;
        }
        WSHandler task = new WSHandler(channel, frame, errorLogger, eventLogger, eventNames);

        // messages from the same client are handled orderly
        LinkingRunnable job = new LinkingRunnable(task);
        LinkingRunnable old = channel.serialTask;
        channel.serialTask = job;
        channel.frameReceived(frame);
        try {
            if (old == null) { // No previous job
                execs.submit(job);
            } else {
                if (!old.next.compareAndSet(null, job)) { // successfully append to previous task
                    // previous message is handled, order is guaranteed.
                    execs.submit(job);
                }
            }
        } catch (RejectedExecutionException e) {
            channel.serialTask = null;
            channel.frameHandled(frame);
            channel.serverClose(1013, "Server overloaded");
            Telemetry.log(errorLogger, "increase :queue-size if this happens often", e);
            Telemetry.log(eventLogger, eventNames.serverStatus503Todo);
        }
    }

    public void clientClose(final AsyncChannel channel, final int status) {
        clientClose(channel, status, "");
    }

    public void clientClose(final AsyncChannel channel, final int status, final String reason) {
        if (!channel.isClosed()) { // server did not close it first
            // has close handler, execute it in another thread
            if (channel.hasCloseHandler()) {
                try {
                    // no need to maintain order
                    execs.submit(new Runnable() {
                        public void run() {
                            try {
                                channel.onClose(status, reason);
                            } catch (Exception e) {
                                Telemetry.log(errorLogger, "on close handler", e);
                                Telemetry.log(eventLogger, eventNames.serverChannelCloseError);
                            }
                        }
                    });
                } catch (RejectedExecutionException e) {
                    /*
                    https://github.com/http-kit/http-kit/issues/152
                    https://github.com/http-kit/http-kit/pull/155

                    When stop-server get called, the thread-pool will call shutdown, wait for sometime
                    for work to be finished.

                    For websocket and long polling with closeHandler registered, we exec closeHandler
                    in the current thread. Get this idea from @pyr, by #155
                     */
                    if (!execs.isShutdown()) {
                        Telemetry.log(errorLogger, "increase :queue-size if this happens often", e);
                        Telemetry.log(eventLogger, eventNames.serverStatus503Todo);
                    }
                    try {
                        channel.onClose(status, reason);
                    } catch (Exception e1) {
                        Telemetry.log(errorLogger, "on close handler", e1);
                        Telemetry.log(eventLogger, eventNames.serverChannelCloseError);
                    }
                }
            } else {
                channel.onClose(status, reason);
            }
        }
    }
}
