package sentinelai;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.imgcodecs.Imgcodecs;

public class SentinelDashboard extends JFrame {

    static {
        OpenCVSupport.ensureLoaded();
    }

    // ======================= COLORS =======================
    private static final Color BG        = new Color(18, 20, 26);
    private static final Color PANEL_BG  = new Color(28, 31, 40);
    private static final Color TEXT      = new Color(230, 233, 240);
    private static final Color MUTED     = new Color(140, 146, 160);
    private static final Color GREEN     = new Color(46, 204, 113);
    private static final Color YELLOW    = new Color(241, 196, 15);
    private static final Color RED       = new Color(231, 76, 60);
    private static final Color ACCENT    = new Color(52, 152, 219);

    // ======================= UI =======================
    private final JLabel videoLabel = new JLabel("Connecting...", SwingConstants.CENTER);
    private final JLabel statusLabel = new JLabel("\u25CF OFFLINE");
    private final JLabel fpsLabel = new JLabel("FPS: --");
    private final JLabel peopleLabel = new JLabel("People: 0");
    private final JLabel riskValueLabel = new JLabel("0%", SwingConstants.CENTER);
    private final JLabel riskLevelLabel = new JLabel("LOW", SwingConstants.CENTER);
    private final JProgressBar riskBar = new JProgressBar(0, 100);
    private final JTextArea incidentLog = new JTextArea();

    // ======================= STATE =======================
    private final IncidentRepository repository = new IncidentRepository();
    private final RiskEngine riskEngine = new RiskEngine(repository, this::appendIncidentLine);
    private volatile boolean running = false;

    // ======================= CONSTRUCTOR =======================
    public SentinelDashboard() {
        super("SentinelAI - Smart Bank Surveillance");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1200, 720);
        setMinimumSize(new Dimension(900, 560));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout(10, 10));
        ((JComponent) getContentPane()).setBorder(new EmptyBorder(10, 10, 10, 10));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildVideoPanel(), BorderLayout.CENTER);
        add(buildSidePanel(), BorderLayout.EAST);

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                stopVideo();
                dispose();
                System.exit(0);
            }
        });

        riskEngine.addSystemLog("System started");
        startVideo();
    }

    // ======================= UI BUILDERS =======================
    private JPanel buildHeader() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(PANEL_BG);
        p.setBorder(new EmptyBorder(12, 16, 12, 16));

        JLabel title = new JLabel("SentinelAI  |  Smart Bank Surveillance & Theft Detection");
        title.setForeground(TEXT);
        title.setFont(new Font("Segoe UI", Font.BOLD, 20));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 18, 0));
        right.setOpaque(false);
        statusLabel.setForeground(RED);
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        fpsLabel.setForeground(MUTED);
        fpsLabel.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        peopleLabel.setForeground(ACCENT);
        peopleLabel.setFont(new Font("Segoe UI", Font.BOLD, 14));
        right.add(peopleLabel);
        right.add(fpsLabel);
        right.add(statusLabel);

        p.add(title, BorderLayout.WEST);
        p.add(right, BorderLayout.EAST);
        return p;
    }

    private JPanel buildVideoPanel() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(PANEL_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(45, 49, 62)),
                new EmptyBorder(6, 6, 6, 6)));

        videoLabel.setForeground(MUTED);
        videoLabel.setFont(new Font("Segoe UI", Font.PLAIN, 16));
        videoLabel.setOpaque(true);
        videoLabel.setBackground(Color.BLACK);
        p.add(videoLabel, BorderLayout.CENTER);
        return p;
    }

    private JPanel buildSidePanel() {
        JPanel side = new JPanel(new BorderLayout(0, 10));
        side.setOpaque(false);
        side.setPreferredSize(new Dimension(340, 0));

        JPanel risk = new JPanel();
        risk.setLayout(new BoxLayout(risk, BoxLayout.Y_AXIS));
        risk.setBackground(PANEL_BG);
        risk.setBorder(new EmptyBorder(14, 16, 14, 16));

        JLabel riskTitle = new JLabel("RISK SCORE");
        riskTitle.setForeground(MUTED);
        riskTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));
        riskTitle.setAlignmentX(Component.CENTER_ALIGNMENT);

        riskValueLabel.setForeground(GREEN);
        riskValueLabel.setFont(new Font("Segoe UI", Font.BOLD, 44));
        riskValueLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        riskLevelLabel.setForeground(GREEN);
        riskLevelLabel.setFont(new Font("Segoe UI", Font.BOLD, 16));
        riskLevelLabel.setAlignmentX(Component.CENTER_ALIGNMENT);

        riskBar.setValue(0);
        riskBar.setForeground(GREEN);
        riskBar.setBackground(new Color(40, 44, 56));
        riskBar.setBorderPainted(false);
        riskBar.setPreferredSize(new Dimension(300, 12));
        riskBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 12));

        risk.add(riskTitle);
        risk.add(Box.createVerticalStrut(6));
        risk.add(riskValueLabel);
        risk.add(riskLevelLabel);
        risk.add(Box.createVerticalStrut(10));
        risk.add(riskBar);

        JPanel logPanel = new JPanel(new BorderLayout(0, 6));
        logPanel.setBackground(PANEL_BG);
        logPanel.setBorder(new EmptyBorder(12, 12, 12, 12));

        JLabel logTitle = new JLabel("INCIDENT LOG");
        logTitle.setForeground(MUTED);
        logTitle.setFont(new Font("Segoe UI", Font.BOLD, 13));

        incidentLog.setEditable(false);
        incidentLog.setBackground(new Color(20, 22, 29));
        incidentLog.setForeground(TEXT);
        incidentLog.setFont(new Font("Consolas", Font.PLAIN, 13));
        incidentLog.setLineWrap(true);
        incidentLog.setWrapStyleWord(true);
        incidentLog.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane scroll = new JScrollPane(incidentLog);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(45, 49, 62)));

        logPanel.add(logTitle, BorderLayout.NORTH);
        logPanel.add(scroll, BorderLayout.CENTER);

        side.add(risk, BorderLayout.NORTH);
        side.add(logPanel, BorderLayout.CENTER);
        return side;
    }

    // ======================= VIDEO & PROCESSING =======================
    private Thread readerThread;
    private Thread processThread;
    private volatile HttpURLConnection activeConn;
    private volatile byte[] latestJpeg;
    private volatile long latestSeq = 0;
    private volatile boolean streamOnline = false;
    private volatile String streamStatus = "Connecting...";

    private void startVideo() {
        if (running) return;
        running = true;
        readerThread = new Thread(this::readerLoop, "esp32-stream-reader");
        processThread = new Thread(this::processLoop, "esp32-processor");
        readerThread.setDaemon(true);
        processThread.setDaemon(true);
        readerThread.start();
        processThread.start();
    }

    private void stopVideo() {
        running = false;
        HttpURLConnection c = activeConn;
        if (c != null) c.disconnect();
        if (readerThread != null) readerThread.interrupt();
        if (processThread != null) processThread.interrupt();
    }

    private void readerLoop() {
        int failures = 0;
        String streamUrl = SentinelConfig.streamUrl();
        int connectTimeout = SentinelConfig.connectTimeoutMs();
        int readTimeout = SentinelConfig.readTimeoutMs();
        int maxBytes = SentinelConfig.maxFrameBytes();

        while (running) {
            HttpURLConnection conn = null;
            try {
                streamOnline = false;
                conn = (HttpURLConnection) URI.create(streamUrl).toURL().openConnection(Proxy.NO_PROXY);
                conn.setConnectTimeout(connectTimeout);
                conn.setReadTimeout(readTimeout);
                conn.setUseCaches(false);
                activeConn = conn;

                int code = conn.getResponseCode();
                if (code != 200) throw new IOException("HTTP " + code);

                try (InputStream raw = conn.getInputStream();
                     BufferedInputStream in = new BufferedInputStream(raw, 32768)) {
                    while (running) {
                        byte[] jpg = MjpegStreamReader.readNextFrame(in, maxBytes);
                        if (jpg == null) continue;
                        failures = 0;
                        latestJpeg = jpg;
                        latestSeq++;
                        streamOnline = true;
                    }
                }
            } catch (Throwable ex) {
                if (!running) break;
                failures++;
                streamOnline = false;
                latestJpeg = null;
                streamStatus = "Camera error (" + failures + "): " + ex.getMessage();
                try { Thread.sleep(Math.min(2000, 300L * failures)); } catch (InterruptedException ie) { break; }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    private void processLoop() {
        OpenCVSupport cv = new OpenCVSupport();
        int detectEvery = SentinelConfig.detectEveryNFrames();
        int frameCounter = 0;
        boolean wasOnline = false;
        long lastSeq = -1;
        long fpsWindowStart = System.currentTimeMillis();
        int fpsFrames = 0;
        String shownStatus = null;

        while (running) {
            try {
                if (!streamOnline) {
                    wasOnline = false;
                    final String msg = streamStatus;
                    if (!msg.equals(shownStatus)) {
                        shownStatus = msg;
                        SwingUtilities.invokeLater(() -> {
                            videoLabel.setIcon(null);
                            videoLabel.setText(msg);
                            statusLabel.setText("\u25CF OFFLINE");
                            statusLabel.setForeground(RED);
                        });
                    }
                    Thread.sleep(200);
                    continue;
                }

                byte[] jpg = latestJpeg;
                long seq = latestSeq;
                if (jpg == null || seq == lastSeq) {
                    Thread.sleep(5);
                    continue;
                }
                lastSeq = seq;
                shownStatus = null;

                Mat frame = Imgcodecs.imdecode(new MatOfByte(jpg), Imgcodecs.IMREAD_COLOR);
                if (frame.empty()) {
                    frame.release();
                    continue;
                }

                boolean runDetect = (frameCounter % detectEvery == 0);
                frameCounter++;

                final boolean finalInZone = cv.annotateAndDetect(frame, runDetect);
                final int people = cv.getLastPeopleCount();
                BufferedImage img = OpenCVSupport.matToBufferedImage(frame);
                frame.release();

                final ImageIcon icon = new ImageIcon(scaleToLabel(img));
                fpsFrames++;
                long now = System.currentTimeMillis();
                String fpsText = null;
                if (now - fpsWindowStart >= 1000) {
                    fpsText = String.format("FPS: %.1f", fpsFrames * 1000.0 / (now - fpsWindowStart));
                    fpsFrames = 0;
                    fpsWindowStart = now;
                }
                final String fpsFinal = fpsText;
                final boolean cameFromOffline = !wasOnline;
                wasOnline = true;

                SwingUtilities.invokeLater(() -> {
                    videoLabel.setText(null);
                    videoLabel.setIcon(icon);
                    statusLabel.setText("\u25CF LIVE");
                    statusLabel.setForeground(GREEN);
                    peopleLabel.setText("People: " + people);
                    if (fpsFinal != null) fpsLabel.setText(fpsFinal);
                    if (cameFromOffline) riskEngine.addSystemLog("Camera connected");
                    riskEngine.onDetection(people, finalInZone);
                    updateRiskUI();
                });

            } catch (InterruptedException ie) {
                break;
            } catch (Throwable ex) {
                System.err.println("Processing error: " + ex);
                try { Thread.sleep(200); } catch (InterruptedException ie) { break; }
            }
        }
    }

    private Image scaleToLabel(BufferedImage img) {
        int lw = videoLabel.getWidth();
        int lh = videoLabel.getHeight();
        if (lw <= 0 || lh <= 0) return img;
        double s = Math.min((double) lw / img.getWidth(), (double) lh / img.getHeight());
        int w = Math.max(1, (int) (img.getWidth() * s));
        int h = Math.max(1, (int) (img.getHeight() * s));
        return img.getScaledInstance(w, h, Image.SCALE_FAST);
    }

    private void updateRiskUI() {
        int score = riskEngine.getRiskScore();
        String level = riskEngine.getRiskLevel();
        Color c = "HIGH".equals(level) ? RED : ("MEDIUM".equals(level) ? YELLOW : GREEN);

        riskBar.setValue(score);
        riskBar.setForeground(c);
        riskValueLabel.setText(score + "%");
        riskValueLabel.setForeground(c);
        riskLevelLabel.setText(level);
        riskLevelLabel.setForeground(c);
    }

    private void appendIncidentLine(String entry) {
        Runnable task = () -> {
            incidentLog.append(entry + "\n");
            incidentLog.setCaretPosition(incidentLog.getDocument().getLength());
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    // ======================= MAIN =======================
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SentinelDashboard().setVisible(true));
    }
}
