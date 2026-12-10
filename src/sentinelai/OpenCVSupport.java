package sentinelai;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

import org.opencv.core.Core;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfDouble;
import org.opencv.core.MatOfRect;
import org.opencv.core.Point;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.HOGDescriptor;

/**
 * OpenCV initialization, HOG people detection, and restricted-zone overlay helpers.
 */
public final class OpenCVSupport implements FrameProcessor {

    private static volatile boolean loaded = false;

    private final HOGDescriptor hog;
    private Rect[] lastBoxes = new Rect[0];

    public OpenCVSupport() {
        ensureLoaded();
        this.hog = new HOGDescriptor();
        this.hog.setSVMDetector(HOGDescriptor.getDefaultPeopleDetector());
    }

    /**
     * Loads OpenCV from system library path, bundled OpenPnP JAR, or configured DLL fallback.
     */
    public static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        try {
            System.loadLibrary(Core.NATIVE_LIBRARY_NAME);
            loaded = true;
            return;
        } catch (UnsatisfiedLinkError ignored) {
            // Try OpenPnP bundled loader next when running via Maven/Docker.
        }
        try {
            Class<?> openCvClass = Class.forName("nu.pattern.OpenCV");
            openCvClass.getMethod("loadLocally").invoke(null);
            loaded = true;
            return;
        } catch (Throwable ignored) {
            // Fall back to explicit local Windows DLL path if configured.
        }
        System.load(SentinelConfig.openCvDllFallback());
        loaded = true;
    }

    @Override
    public ProcessedFrame process(byte[] jpegBytes, boolean runDetection) {
        Mat frame = Imgcodecs.imdecode(new MatOfByte(jpegBytes), Imgcodecs.IMREAD_COLOR);
        if (frame.empty()) {
            frame.release();
            return null;
        }
        try {
            boolean inZone = annotateAndDetect(frame, runDetection);
            MatOfByte out = new MatOfByte();
            try {
                Imgcodecs.imencode(".jpg", frame, out);
                return new ProcessedFrame(out.toArray(), lastBoxes.length, inZone);
            } finally {
                out.release();
            }
        } finally {
            frame.release();
        }
    }

    public boolean annotateAndDetect(Mat frame, boolean runDetection) {
        int zoneX = 10;
        int zoneY = 10;
        int zoneW = frame.width() / 2;
        int zoneH = frame.height() - 20;

        Imgproc.rectangle(frame, new Point(zoneX, zoneY),
                new Point(zoneX + zoneW, zoneY + zoneH),
                new Scalar(0, 0, 255), 2);
        Imgproc.putText(frame, "RESTRICTED ZONE", new Point(zoneX + 10, zoneY + 30),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.7, new Scalar(0, 0, 255), 2);

        if (runDetection) {
            lastBoxes = detectPeople(hog, frame);
        }

        boolean currentInZone = false;
        for (Rect r : lastBoxes) {
            Imgproc.rectangle(frame, r.tl(), r.br(), new Scalar(0, 255, 0), 2);
            Imgproc.putText(frame, "Person", new Point(r.x, Math.max(14, r.y - 6)),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 0.5, new Scalar(0, 255, 0), 1);

            if (r.x < (zoneX + zoneW) && (r.x + r.width) > zoneX
                    && r.y < (zoneY + zoneH) && (r.y + r.height) > zoneY) {
                currentInZone = true;
            }
        }
        return currentInZone;
    }

    public int getLastPeopleCount() {
        return lastBoxes.length;
    }

    public static Rect[] detectPeople(HOGDescriptor hog, Mat frame) {
        Mat gray = new Mat();
        MatOfRect found = new MatOfRect();
        MatOfDouble weights = new MatOfDouble();
        try {
            Imgproc.cvtColor(frame, gray, Imgproc.COLOR_BGR2GRAY);
            hog.detectMultiScale(gray, found, weights, 0.0,
                    new Size(8, 8), new Size(16, 16), 1.05, 2.0, false);
            return found.toArray();
        } finally {
            gray.release();
            found.release();
            weights.release();
        }
    }

    public static BufferedImage matToBufferedImage(Mat m) {
        int type = (m.channels() == 1) ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_3BYTE_BGR;
        BufferedImage img = new BufferedImage(m.cols(), m.rows(), type);
        byte[] data = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        m.get(0, 0, data);
        return img;
    }
}
