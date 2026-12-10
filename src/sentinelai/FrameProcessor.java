package sentinelai;

/**
 * Abstraction for running person and restricted-zone detection on a JPEG frame.
 */
public interface FrameProcessor {

    record ProcessedFrame(byte[] annotatedJpeg, int peopleCount, boolean inRestrictedZone) {}

    ProcessedFrame process(byte[] jpegBytes, boolean runDetection);
}
