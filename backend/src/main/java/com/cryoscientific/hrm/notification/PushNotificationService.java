package com.cryoscientific.hrm.notification;

import com.cryoscientific.hrm.auth.Role;
import com.cryoscientific.hrm.department.Department;
import com.cryoscientific.hrm.department.DepartmentRepository;
import com.cryoscientific.hrm.employee.Employee;
import com.cryoscientific.hrm.leave.LeaveRequest;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Firebase Cloud Messaging (FCM) sender for Phase 2 Android push notifications.
 * Safely acts as a no-op until FIREBASE_SERVICE_ACCOUNT_BASE64 or FIREBASE_SERVICE_ACCOUNT_JSON is configured.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushNotificationService {

    public static final String ANDROID_CHANNEL_ID = "cryohrm_alerts";

    private final DeviceTokenRepository deviceTokenRepository;
    private final DepartmentRepository departmentRepository;

    // Deduplicates late-login / timeout push alerts per employee per calendar date
    private final java.util.concurrent.ConcurrentHashMap<String, Boolean> lateAlertsSent = new java.util.concurrent.ConcurrentHashMap<>();

    @Value("${app.firebase.service-account-base64:}")
    private String serviceAccountBase64;

    @Value("${app.firebase.service-account-json:}")
    private String serviceAccountJson;

    private volatile boolean initialized = false;
    private volatile boolean enabled = false;
    private volatile String lastError = null;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "cryohrm-fcm");
        t.setDaemon(true);
        return t;
    });

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void initFirebase() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            if (!FirebaseApp.getApps().isEmpty()) {
                enabled = true;
                log.info("[PUSH] FirebaseApp already initialized.");
                return;
            }
            byte[] credBytes = resolveCredentialBytes();
            if (credBytes == null || credBytes.length == 0) {
                log.info("[PUSH] Firebase credentials not set; push notifications are disabled until configured.");
                enabled = false;
                lastError = "FIREBASE_SERVICE_ACCOUNT_BASE64 / FIREBASE_SERVICE_ACCOUNT_JSON env var is empty.";
                return;
            }
            GoogleCredentials credentials = GoogleCredentials.fromStream(new ByteArrayInputStream(credBytes));
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(credentials)
                    .build();
            FirebaseApp.initializeApp(options);
            enabled = true;
            lastError = null;
            log.info("[PUSH] Firebase Cloud Messaging initialized successfully.");
        } catch (Exception ex) {
            enabled = false;
            lastError = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            log.warn("[PUSH] Failed to initialize Firebase Admin SDK: {}", lastError);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getLastError() {
        return lastError;
    }

    /**
     * Trigger 1: Leave request submitted.
     * - Regular employee -> notifies their Department Team Lead, assigned Manager, all MANAGER users, AND HR_ADMIN.
     * - Team Leader -> notifies assigned Manager, all MANAGER users, AND HR_ADMIN.
     */
    public void notifyNewLeaveRequest(Employee requester, LeaveRequest lr, boolean requesterIsTeamLead) {
        if (requester == null || lr == null) {
            return;
        }
        Set<String> tokens = new LinkedHashSet<>();
        // Always notify HR_ADMIN & MANAGER users
        deviceTokenRepository.findByRole(Role.HR_ADMIN).forEach(dt -> tokens.add(dt.getToken()));
        deviceTokenRepository.findByRole(Role.MANAGER).forEach(dt -> tokens.add(dt.getToken()));
        // Also explicitly notify requester's assigned reportingManagerId
        if (requester.getReportingManagerId() != null && !requester.getReportingManagerId().isBlank()) {
            deviceTokenRepository.findByEmployeeId(requester.getReportingManagerId())
                    .forEach(dt -> tokens.add(dt.getToken()));
        }

        // Notify Department Team Lead when a regular employee applies (Step 1 approver)
        if (!requesterIsTeamLead && requester.getDepartmentId() != null && !requester.getDepartmentId().isBlank()) {
            deviceTokenRepository.findByRoleAndDepartmentId(Role.DEPARTMENT_HEAD, requester.getDepartmentId())
                    .forEach(dt -> tokens.add(dt.getToken()));
            departmentRepository.findById(requester.getDepartmentId())
                    .map(Department::getHeadEmployeeId)
                    .filter(headId -> headId != null && !headId.isBlank())
                    .ifPresent(headId -> deviceTokenRepository.findByEmployeeId(headId)
                            .forEach(dt -> tokens.add(dt.getToken())));
        }

        String name = requester.getFullName() != null ? requester.getFullName() : requester.getEmployeeId();
        String rolePrefix = requesterIsTeamLead ? "Team Lead " : "";
        String durLabel = lr.getDurationType() == LeaveRequest.DurationType.HALF_DAY
                ? "Half Day (" + lr.getHalfDayStartTime() + "–" + lr.getHalfDayEndTime() + ")"
                : lr.getStartDate() + " to " + lr.getEndDate();
        String title = "New " + lr.getLeaveType() + " Request";
        String body = rolePrefix + name + " requested " + lr.getLeaveType() + " (" + durLabel + ").";
        sendAsync(tokens, title, body, "/admin/leaves", Map.of("type", "LEAVE_APPLIED", "requestId", String.valueOf(lr.getId())));
    }

    /**
     * Trigger 1b: Step 1 (Team Leader) approved -> notifies requester AND Managers/HR_ADMIN for Step 2 final approval.
     */
    public void notifyTeamLeadStepApproved(LeaveRequest lr, Employee requester, boolean requesterIsTeamLead) {
        if (lr == null || lr.getInternalEmployeeId() == null) {
            return;
        }
        String routeEmp = requesterIsTeamLead ? "/admin/my-leaves" : "/employee/leaves";
        Set<String> empTokens = new LinkedHashSet<>();
        deviceTokenRepository.findByEmployeeId(lr.getInternalEmployeeId()).forEach(dt -> empTokens.add(dt.getToken()));
        sendAsync(
                empTokens,
                lr.getLeaveType() + " Request — Team Lead Approved",
                "Step 1 approved by Team Leader (" + lr.getStartDate() + "). Awaiting Manager final approval.",
                routeEmp,
                Map.of("type", "LEAVE_STEP1_APPROVED", "status", lr.getStatus().name())
        );

        Set<String> mgrTokens = new LinkedHashSet<>();
        deviceTokenRepository.findByRole(Role.HR_ADMIN).forEach(dt -> mgrTokens.add(dt.getToken()));
        deviceTokenRepository.findByRole(Role.MANAGER).forEach(dt -> mgrTokens.add(dt.getToken()));
        if (requester != null && requester.getReportingManagerId() != null && !requester.getReportingManagerId().isBlank()) {
            deviceTokenRepository.findByEmployeeId(requester.getReportingManagerId()).forEach(dt -> mgrTokens.add(dt.getToken()));
        }
        String name = (requester != null && requester.getFullName() != null) ? requester.getFullName() : lr.getInternalEmployeeId();
        sendAsync(
                mgrTokens,
                "Final Approval Needed — " + lr.getLeaveType(),
                name + "'s " + lr.getLeaveType() + " request was approved by Team Leader and awaits your final approval.",
                "/admin/leaves",
                Map.of("type", "LEAVE_PENDING_MANAGER", "requestId", String.valueOf(lr.getId()))
        );
    }

    /**
     * Trigger 2b: Instant push notification when an employee logs in AFTER cutoff time (e.g. 9:31 AM -> Half Day / Late Timeout).
     * Deduplicated once per employee per calendar day.
     */
    public void notifyLateLoginTimeout(String employeeId, String dateStr, String loginTimeStr, long lateMinutes, boolean isTeamLead) {
        if (employeeId == null || employeeId.isBlank() || lateMinutes <= 0) {
            return;
        }
        String dedupKey = employeeId.trim().toUpperCase(Locale.ROOT) + "|" + dateStr;
        if (lateAlertsSent.putIfAbsent(dedupKey, Boolean.TRUE) != null) {
            return;
        }
        long hrs = lateMinutes / 60;
        long mins = lateMinutes % 60;
        String lateLabel = hrs + "hr " + mins + " min";
        Set<String> tokens = new LinkedHashSet<>();
        deviceTokenRepository.findByEmployeeId(employeeId).forEach(dt -> tokens.add(dt.getToken()));
        String route = isTeamLead ? "/admin/attendance" : "/employee/attendance";
        sendAsync(
                tokens,
                "Late Login — Time Out Alert",
                "You logged in at " + loginTimeStr + " (late by " + lateLabel + "). Today's attendance is flagged as Half Day.",
                route,
                Map.of("type", "LATE_LOGIN_TIMEOUT", "date", String.valueOf(dateStr))
        );
    }

    /**
     * Trigger 2: Leave request approved or rejected -> notifies requester.
     */
    public void notifyLeaveDecision(LeaveRequest lr, boolean requesterIsTeamLead) {
        if (lr == null || lr.getInternalEmployeeId() == null) {
            return;
        }
        Set<String> tokens = new LinkedHashSet<>();
        deviceTokenRepository.findByEmployeeId(lr.getInternalEmployeeId())
                .forEach(dt -> tokens.add(dt.getToken()));

        String decision = lr.getStatus() == LeaveRequest.Status.APPROVED ? "Approved" : "Rejected";
        String title = lr.getLeaveType() + " Request " + decision;
        StringBuilder body = new StringBuilder("Your ")
                .append(lr.getLeaveType())
                .append(" request (")
                .append(lr.getStartDate())
                .append(" to ")
                .append(lr.getEndDate())
                .append(") was ")
                .append(decision.toLowerCase(Locale.ROOT))
                .append(".");
        if (lr.getReviewNote() != null && !lr.getReviewNote().isBlank()) {
            body.append(" Note: ").append(lr.getReviewNote().trim());
        }
        String route = requesterIsTeamLead ? "/admin/my-leaves" : "/employee/leaves";
        sendAsync(tokens, title, body.toString(), route, Map.of("type", "LEAVE_DECISION", "status", lr.getStatus().name()));
    }

    /**
     * Trigger 3: 9:45 AM reminder for active employees with no check-in punch today.
     */
    public void notifyMissingLoginReminder(String employeeId, boolean isTeamLead) {
        if (employeeId == null || employeeId.isBlank()) {
            return;
        }
        Set<String> tokens = new LinkedHashSet<>();
        deviceTokenRepository.findByEmployeeId(employeeId).forEach(dt -> tokens.add(dt.getToken()));
        String route = isTeamLead ? "/admin/my-leaves" : "/employee/leaves";
        sendAsync(
                tokens,
                "Attendance Reminder — Not Logged In",
                "It's 9:45 AM and no login punch is recorded today. Please check in on the biometric terminal or apply for leave.",
                route,
                Map.of("type", "LOGIN_REMINDER_945")
        );
    }

    /**
     * Sends a synchronous test push to verify Firebase end-to-end (used by HR_ADMIN).
     */
    public int sendTestToUser(String userId, String title, String body) {
        if (!enabled) {
            return 0;
        }
        List<String> tokens = deviceTokenRepository.findAll().stream()
                .filter(dt -> userId == null || userId.equals(dt.getUserId()))
                .map(DeviceToken::getToken)
                .distinct()
                .toList();
        return sendBatch(tokens, title, body, "/admin", Map.of("type", "TEST"));
    }

    private void sendAsync(Collection<String> tokens, String title, String body, String route, Map<String, String> extraData) {
        int count = tokens == null ? 0 : tokens.size();
        if (!enabled) {
            log.warn("[PUSH] Skipped '{}': Firebase is NOT enabled (lastError={}).", title, lastError);
            return;
        }
        if (count == 0) {
            log.info("[PUSH] Skipped '{}': 0 registered Android device tokens matched recipient(s).", title);
            return;
        }
        List<String> copy = new ArrayList<>(tokens);
        log.info("[PUSH] Queueing '{}' to {} device token(s).", title, copy.size());
        executor.submit(() -> {
            int delivered = sendBatch(copy, title, body, route, extraData);
            log.info("[PUSH] Delivered {}/{} notification(s) for '{}'.", delivered, copy.size(), title);
        });
    }

    private int sendBatch(Collection<String> tokens, String title, String body, String route, Map<String, String> extraData) {
        if (!enabled || tokens == null || tokens.isEmpty()) {
            return 0;
        }
        int sent = 0;
        for (String token : tokens) {
            if (token == null || token.isBlank()) {
                continue;
            }
            try {
                Message.Builder builder = Message.builder()
                        .setToken(token)
                        .setNotification(Notification.builder()
                                .setTitle(title)
                                .setBody(body)
                                .build())
                        .setAndroidConfig(AndroidConfig.builder()
                                .setPriority(AndroidConfig.Priority.HIGH)
                                .setNotification(AndroidNotification.builder()
                                        .setChannelId(ANDROID_CHANNEL_ID)
                                        .setSound("default")
                                        .setDefaultVibrateTimings(true)
                                        .build())
                                .build())
                        .putData("route", route == null ? "/" : route);
                if (extraData != null) {
                    extraData.forEach(builder::putData);
                }
                FirebaseMessaging.getInstance().send(builder.build());
                sent++;
            } catch (FirebaseMessagingException ex) {
                MessagingErrorCode code = ex.getMessagingErrorCode();
                if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) {
                    deviceTokenRepository.deleteByToken(token);
                    log.info("[PUSH] Removed stale FCM token ({}).", code);
                } else {
                    log.warn("[PUSH] FCM send failed ({}): {}", code, ex.getMessage());
                }
            } catch (Exception ex) {
                log.warn("[PUSH] Unexpected FCM error: {}", ex.getMessage());
            }
        }
        return sent;
    }

    private byte[] resolveCredentialBytes() {
        if (serviceAccountBase64 != null && !serviceAccountBase64.isBlank()) {
            // MIME decoder safely ignores any accidental newlines/spaces pasted into Render env vars
            return Base64.getMimeDecoder().decode(serviceAccountBase64.trim());
        }
        if (serviceAccountJson != null && !serviceAccountJson.isBlank()) {
            return serviceAccountJson.trim().getBytes(StandardCharsets.UTF_8);
        }
        return null;
    }
}
