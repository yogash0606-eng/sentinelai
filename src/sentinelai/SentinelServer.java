package sentinelai;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

/**
 * Headless HTTP/MJPEG surveillance server for Docker and browser dashboards.
 */
public class SentinelServer {

    private static final String BOUNDARY = "sentinelframe";

    private final IncidentRepository repository = new IncidentRepository();
    private final RiskEngine riskEngine = new RiskEngine(repository, null);
    private final FrameProcessor frameProcessor = loadFrameProcessor();

    private volatile boolean running = true;
    private volatile boolean demoMode = SentinelConfig.demoMode();
    private volatile String demoScenario = "patrol";
    private volatile boolean streamOnline = false;
    private volatile String streamStatus = "Initializing...";
    private volatile byte[] latestRawJpeg;
    private volatile byte[] latestAnnotatedJpeg;
    private volatile long latestSeq = 0;
    private volatile double currentFps = 0.0;

    public static void main(String[] args) throws Exception {
        SentinelServer server = new SentinelServer();
        server.start();
    }

    private static FrameProcessor loadFrameProcessor() {
        try {
            return (FrameProcessor) Class.forName("sentinelai.OpenCVSupport")
                    .getDeclaredConstructor()
                    .newInstance();
        } catch (Throwable t) {
            System.err.println("OpenCV unavailable; using Java2D simulation processor: " + t.getMessage());
            return null;
        }
    }

    public void start() throws IOException {
        repository.ensureSchema();
        riskEngine.addSystemLog("SentinelServer started (demoMode=" + demoMode + ")");

        Thread reader = new Thread(this::cameraReaderLoop, "camera-reader");
        Thread processor = new Thread(this::processingLoop, "frame-processor");
        reader.setDaemon(true);
        processor.setDaemon(true);
        reader.start();
        processor.start();

        int port = SentinelConfig.serverPort();
        HttpServer http = HttpServer.create(new InetSocketAddress(port), 0);
        http.setExecutor(Executors.newCachedThreadPool());

        http.createContext("/health", this::handleHealth);
        http.createContext("/api/status", this::handleStatus);
        http.createContext("/api/incidents", this::handleIncidents);
        http.createContext("/api/simulate", this::handleSimulate);
        http.createContext("/stream", this::handleMjpegStream);
        http.createContext("/", this::handleStatic);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running = false;
            http.stop(1);
        }));

        http.start();
        System.out.println("SentinelServer listening on http://0.0.0.0:" + port);
    }

    private void cameraReaderLoop() {
        int failures = 0;
        String streamUrl = SentinelConfig.streamUrl();
        int connectTimeout = SentinelConfig.connectTimeoutMs();
        int readTimeout = SentinelConfig.readTimeoutMs();
        int maxBytes = SentinelConfig.maxFrameBytes();

        while (running) {
            if (demoMode) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            HttpURLConnection conn = null;
            try {
                streamOnline = false;
                conn = (HttpURLConnection) URI.create(streamUrl).toURL().openConnection(Proxy.NO_PROXY);
                conn.setConnectTimeout(connectTimeout);
                conn.setReadTimeout(readTimeout);
                conn.setUseCaches(false);
                if (conn.getResponseCode() != 200) {
                    throw new IOException("HTTP " + conn.getResponseCode());
                }
                try (InputStream raw = conn.getInputStream();
                     BufferedInputStream in = new BufferedInputStream(raw, 32768)) {
                    while (running && !demoMode) {
                        byte[] jpg = MjpegStreamReader.readNextFrame(in, maxBytes);
                        if (jpg == null) continue;
                        failures = 0;
                        latestRawJpeg = jpg;
                        latestSeq++;
                        streamOnline = true;
                        streamStatus = "LIVE";
                    }
                }
            } catch (Throwable ex) {
                if (!running) break;
                failures++;
                streamOnline = false;
                streamStatus = "Camera offline (" + failures + "): " + ex.getMessage();
                try {
                    Thread.sleep(Math.min(3000, 500L * failures));
                } catch (InterruptedException e) {
                    break;
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    private void processingLoop() {
        long lastSeq = -1;
        int frameCounter = 0;
        int detectEvery = SentinelConfig.detectEveryNFrames();
        long fpsWindowStart = System.currentTimeMillis();
        int fpsFrames = 0;
        long simTick = 0;

        while (running) {
            try {
                if (demoMode || !streamOnline) {
                    simTick++;
                    renderDemoFrame(simTick);
                    fpsFrames++;
                    long now = System.currentTimeMillis();
                    if (now - fpsWindowStart >= 1000) {
                        currentFps = fpsFrames * 1000.0 / (now - fpsWindowStart);
                        fpsFrames = 0;
                        fpsWindowStart = now;
                    }
                    Thread.sleep(150);
                    continue;
                }

                byte[] jpg = latestRawJpeg;
                long seq = latestSeq;
                if (jpg == null || seq == lastSeq) {
                    Thread.sleep(10);
                    continue;
                }
                lastSeq = seq;

                if (frameProcessor != null) {
                    FrameProcessor.ProcessedFrame pf =
                            frameProcessor.process(jpg, (frameCounter % detectEvery) == 0);
                    frameCounter++;
                    if (pf != null) {
                        latestAnnotatedJpeg = pf.annotatedJpeg();
                        riskEngine.onDetection(pf.peopleCount(), pf.inRestrictedZone());
                    }
                } else {
                    latestAnnotatedJpeg = jpg;
                }

                fpsFrames++;
                long now = System.currentTimeMillis();
                if (now - fpsWindowStart >= 1000) {
                    currentFps = fpsFrames * 1000.0 / (now - fpsWindowStart);
                    fpsFrames = 0;
                    fpsWindowStart = now;
                }
            } catch (InterruptedException e) {
                break;
            } catch (Throwable t) {
                System.err.println("Server processing error: " + t.getMessage());
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    private void renderDemoFrame(long tick) throws IOException {
        int w = 640;
        int h = 360;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(new Color(14, 17, 24));
        g.fillRect(0, 0, w, h);

        // Subtle vault floor grid
        g.setColor(new Color(30, 35, 48));
        for (int x = 0; x < w; x += 40) g.drawLine(x, 0, x, h);
        for (int y = 0; y < h; y += 40) g.drawLine(0, y, w, y);

        // Restricted zone (left half)
        int zoneX = 10, zoneY = 10, zoneW = w / 2, zoneH = h - 20;
        g.setColor(new Color(231, 76, 60, 28));
        g.fillRect(zoneX, zoneY, zoneW, zoneH);
        g.setColor(new Color(231, 76, 60));
        g.setStroke(new BasicStroke(2f));
        g.drawRect(zoneX, zoneY, zoneW, zoneH);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.drawString("RESTRICTED ZONE", zoneX + 12, zoneY + 26);

        int people = 0;
        boolean inZone = false;
        int px = -1;
        int py = 120;

        if ("zone".equals(demoScenario)) {
            people = 1;
            inZone = true;
            px = 140 + (int) (Math.sin(tick * 0.15) * 40);
        } else if ("person".equals(demoScenario)) {
            people = 1;
            px = 420 + (int) (Math.cos(tick * 0.15) * 45);
        } else if ("patrol".equals(demoScenario)) {
            double phase = (tick % 80) / 80.0;
            if (phase > 0.2 && phase < 0.85) {
                people = 1;
                px = (int) (540 - (phase - 0.2) * 560);
                inZone = px < (zoneX + zoneW);
            }
        }

        if (people > 0) {
            g.setColor(new Color(46, 204, 113));
            g.drawRect(px, py, 56, 130);
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.drawString("Person", px, Math.max(20, py - 6));
        }

        g.setColor(new Color(200, 206, 220));
        g.setFont(new Font("Monospaced", Font.PLAIN, 12));
        g.drawString("SENTINELAI DOCKER FEED | MODE: " + (demoMode ? "SIMULATED" : "FALLBACK"), 16, h - 16);
        g.dispose();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        latestAnnotatedJpeg = baos.toByteArray();
        riskEngine.onDetection(people, inZone);
    }

    // ======================= HTTP HANDLERS =======================
    private void handleHealth(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        sendJson(ex, 200, "{\"status\":\"ok\",\"service\":\"sentinelai\"}");
    }

    private void handleStatus(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"online\":").append(streamOnline || demoMode).append(",");
        sb.append("\"cameraOnline\":").append(streamOnline).append(",");
        sb.append("\"demoMode\":").append(demoMode).append(",");
        sb.append("\"demoScenario\":\"").append(escapeJson(demoScenario)).append("\",");
        sb.append("\"streamStatus\":\"").append(escapeJson(demoMode ? "SIMULATED" : streamStatus)).append("\",");
        sb.append("\"fps\":").append(String.format(java.util.Locale.US, "%.1f", currentFps)).append(",");
        sb.append("\"people\":").append(riskEngine.getLastPeopleCount()).append(",");
        sb.append("\"inRestrictedZone\":").append(riskEngine.isInRestrictedZone()).append(",");
        sb.append("\"isLoitering\":").append(riskEngine.isLoitering()).append(",");
        sb.append("\"riskScore\":").append(riskEngine.getRiskScore()).append(",");
        sb.append("\"riskLevel\":\"").append(riskEngine.getRiskLevel()).append("\",");
        sb.append("\"incidents\":[");
        List<String> incidents = riskEngine.getRecentIncidents();
        for (int i = 0; i < incidents.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(incidents.get(i))).append("\"");
        }
        sb.append("]}");
        sendJson(ex, 200, sb.toString());
    }

    private void handleIncidents(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        List<IncidentRepository.IncidentRecord> rows = repository.fetchRecent(50);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rows.size(); i++) {
            IncidentRepository.IncidentRecord r = rows.get(i);
            if (i > 0) sb.append(",");
            sb.append("{")
              .append("\"id\":").append(r.id()).append(",")
              .append("\"eventType\":\"").append(escapeJson(r.eventType())).append("\",")
              .append("\"riskScore\":").append(r.riskScore()).append(",")
              .append("\"description\":\"").append(escapeJson(r.description())).append("\",")
              .append("\"createdAt\":\"").append(escapeJson(r.createdAt())).append("\"")
              .append("}");
        }
        sb.append("]");
        sendJson(ex, 200, sb.toString());
    }

    private void handleSimulate(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        String query = ex.getRequestURI().getQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                String[] kv = pair.split("=", 2);
                if (kv.length == 2 && "scenario".equals(kv[0])) {
                    String val = kv[1];
                    if ("reset".equals(val)) {
                        riskEngine.reset();
                        demoScenario = "clear";
                    } else if ("clear".equals(val) || "person".equals(val)
                            || "zone".equals(val) || "patrol".equals(val)) {
                        demoMode = true;
                        demoScenario = val;
                    }
                } else if (kv.length == 2 && "demo".equals(kv[0])) {
                    demoMode = Boolean.parseBoolean(kv[1]);
                }
            }
        }
        sendJson(ex, 200, "{\"demoMode\":" + demoMode + ",\"scenario\":\"" + escapeJson(demoScenario) + "\"}");
    }

    private void handleMjpegStream(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        Headers h = ex.getResponseHeaders();
        addCorsHeaders(h);
        h.set("Content-Type", "multipart/x-mixed-replace; boundary=" + BOUNDARY);
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, 0);

        try (OutputStream os = ex.getResponseBody()) {
            while (running) {
                byte[] frame = latestAnnotatedJpeg;
                if (frame != null) {
                    String header = "--" + BOUNDARY + "\r\n"
                            + "Content-Type: image/jpeg\r\n"
                            + "Content-Length: " + frame.length + "\r\n\r\n";
                    os.write(header.getBytes(StandardCharsets.US_ASCII));
                    os.write(frame);
                    os.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                    os.flush();
                }
                Thread.sleep(100);
            }
        } catch (IOException | InterruptedException ignored) {
            // Client disconnected or server shutting down.
        }
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        if (handleCorsPreflight(ex)) return;
        String reqPath = ex.getRequestURI().getPath();
        if (reqPath == null || "/".equals(reqPath)) {
            reqPath = "/index.html";
        }
        Path root = Path.of(SentinelConfig.webRoot()).toAbsolutePath().normalize();
        Path target = root.resolve(reqPath.substring(1)).normalize();
        if (!target.startsWith(root) || !Files.isRegularFile(target)) {
            byte[] notFound = "Not Found".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(404, notFound.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(notFound);
            }
            return;
        }
        Headers h = ex.getResponseHeaders();
        addCorsHeaders(h);
        h.set("Content-Type", contentType(target.getFileName().toString()));
        byte[] bytes = Files.readAllBytes(target);
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static boolean handleCorsPreflight(HttpExchange ex) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            addCorsHeaders(ex.getResponseHeaders());
            ex.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private static void addCorsHeaders(Headers h) {
        h.set("Access-Control-Allow-Origin", "*");
        h.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        h.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        addCorsHeaders(h);
        h.set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String contentType(String name) {
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".css")) return "text/css; charset=utf-8";
        if (name.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        if (name.endsWith(".svg")) return "image/svg+xml";
        if (name.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
