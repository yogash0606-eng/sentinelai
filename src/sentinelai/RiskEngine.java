package sentinelai;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Evaluates detection events for zone intrusion, loitering, and overall risk score.
 */
public class RiskEngine {

    private static final long LOITERING_TIME_LIMIT_MS = 60_000L;
    private static final long HIGH_ALERT_COOLDOWN_MS = 10_000L;
    private static final int MAX_LOG_ENTRIES = 200;

    private final IncidentRepository repository;
    private final Consumer<String> incidentListener;
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");
    private final Deque<String> recentIncidents = new ArrayDeque<>();

    private int riskScore = 0;
    private int lastPeopleCount = -1;
    private long lastHighAlertTime = 0;
    private long personFirstSeenTime = 0;
    private boolean isLoitering = false;
    private boolean inRestrictedZone = false;

    public RiskEngine(IncidentRepository repository, Consumer<String> incidentListener) {
        this.repository = repository;
        this.incidentListener = incidentListener;
    }

    public synchronized void addSystemLog(String msg) {
        String entry = "[" + timeFmt.format(new Date()) + "] " + msg;
        recentIncidents.addLast(entry);
        while (recentIncidents.size() > MAX_LOG_ENTRIES) {
            recentIncidents.removeFirst();
        }
        if (incidentListener != null) {
            incidentListener.accept(entry);
        }
    }

    public synchronized void reset() {
        riskScore = 0;
        lastPeopleCount = -1;
        lastHighAlertTime = 0;
        personFirstSeenTime = 0;
        isLoitering = false;
        inRestrictedZone = false;
        addSystemLog("Risk state reset");
    }

    /**
     * Updates risk state and emits incidents from a single frame evaluation.
     */
    public synchronized void onDetection(int people, boolean inZone) {
        long now = System.currentTimeMillis();

        if (inZone && !inRestrictedZone) {
            inRestrictedZone = true;
            String msg = "UNAUTHORIZED ZONE ENTRY";
            addSystemLog(msg);
            repository.saveAsync("Unauthorized Zone", riskScore, msg);
            riskScore = Math.min(100, riskScore + 30);
        } else if (!inZone && inRestrictedZone) {
            inRestrictedZone = false;
            addSystemLog("Left restricted zone");
        }

        if (people > 0) {
            if (personFirstSeenTime == 0) {
                personFirstSeenTime = now;
            } else if (!isLoitering && (now - personFirstSeenTime) > LOITERING_TIME_LIMIT_MS) {
                isLoitering = true;
                String msg = "LOITERING: Person present > " + (LOITERING_TIME_LIMIT_MS / 1000) + "s";
                addSystemLog(msg);
                repository.saveAsync("Loitering", riskScore, msg);
                riskScore = Math.min(100, riskScore + 15);
            }
        } else {
            personFirstSeenTime = 0;
            isLoitering = false;
        }

        if (people > 0) {
            riskScore = Math.min(100, riskScore + 8 * people);
        } else {
            riskScore = Math.max(0, riskScore - 3);
        }

        if (people != lastPeopleCount) {
            if (people > 0) {
                String msg = "Person detected (count: " + people + ")";
                addSystemLog(msg);
                repository.saveAsync("Person Detected", riskScore, msg);
            } else if (lastPeopleCount > 0) {
                addSystemLog("Area clear");
            }
            lastPeopleCount = people;
        }

        if (riskScore >= 70 && now - lastHighAlertTime > HIGH_ALERT_COOLDOWN_MS) {
            String msg = "HIGH RISK ALERT - score " + riskScore + "%";
            addSystemLog(msg);
            repository.saveAsync("High Risk Alert", riskScore, msg);
            lastHighAlertTime = now;
        }
    }

    public synchronized int getRiskScore() {
        return riskScore;
    }

    public synchronized String getRiskLevel() {
        if (riskScore >= 70) return "HIGH";
        if (riskScore >= 35) return "MEDIUM";
        return "LOW";
    }

    public synchronized int getLastPeopleCount() {
        return Math.max(0, lastPeopleCount);
    }

    public synchronized boolean isInRestrictedZone() {
        return inRestrictedZone;
    }

    public synchronized boolean isLoitering() {
        return isLoitering;
    }

    public synchronized List<String> getRecentIncidents() {
        return new ArrayList<>(recentIncidents);
    }
}
