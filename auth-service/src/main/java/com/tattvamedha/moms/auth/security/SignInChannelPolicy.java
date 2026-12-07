package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.AuthServiceException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Which accounts may sign in through which application. Each client names itself in {@value #HEADER}:
 * the web portal ("MOMS Web Portal"), the staff app ("MOMS Staff") and the patient app ("Swastya").
 * <ul>
 *   <li>Web portal: platform administrators, and staff whose "Web portal" access is on.</li>
 *   <li>MOMS Staff: staff whose "Mobile app" access is on.</li>
 *   <li>Swastya (app) and Swastya Web (the patient area of the web portal): patients, with the same account.</li>
 * </ul>
 * Requests without the header (scripts, integration tests, older app builds) are not channel-checked. This is a
 * product rule, not the security boundary: what a token may do is still decided by its permissions.
 */
@Component
public class SignInChannelPolicy {

    public static final String HEADER = "X-Client-Application";

    public enum Channel { WEB_PORTAL, STAFF_APP, PATIENT_APP, PATIENT_WEB, UNSPECIFIED }

    public Channel currentChannel() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return Channel.UNSPECIFIED;
        }
        HttpServletRequest request = attributes.getRequest();
        return channelOf(request.getHeader(HEADER));
    }

    public static Channel channelOf(String header) {
        if (header == null || header.isBlank()) return Channel.UNSPECIFIED;
        String value = header.trim().toLowerCase(Locale.ROOT);
        if (value.equals("moms web portal") || value.equals("web-portal")) return Channel.WEB_PORTAL;
        if (value.equals("moms staff") || value.equals("staff-app")) return Channel.STAFF_APP;
        if (value.equals("swastya") || value.equals("patient-app")) return Channel.PATIENT_APP;
        if (value.equals("swastya web") || value.equals("patient-web")) return Channel.PATIENT_WEB;
        return Channel.UNSPECIFIED;
    }

    /** Refuses the sign-in (or token refresh) when the account may not use the calling application. */
    public void check(UserAccount user) {
        check(user, currentChannel());
    }

    public void check(UserAccount user, Channel channel) {
        UserType type = user.getUserType();
        switch (channel) {
            case UNSPECIFIED -> { }
            case WEB_PORTAL -> {
                if (type == UserType.HEALTHCARE_USER_CONSUMER) {
                    refuse("This account is for the Swastya patient app. Please sign in there.");
                }
                if (type == UserType.STAFF && !user.isWebAccessEnabled()) {
                    refuse("Your account is not enabled for the web portal. Ask your hospital administrator to turn on web portal access.");
                }
                if (type == UserType.SERVICE) refuse("This account cannot sign in to the web portal.");
            }
            case STAFF_APP -> {
                if (type == UserType.HEALTHCARE_USER_CONSUMER) {
                    refuse("This account is for the Swastya patient app. Please sign in there.");
                }
                if (type == UserType.STAFF && !user.isMobileAccessEnabled()) {
                    refuse("Your account is not enabled for the MOMS Staff app. Ask your hospital administrator to turn on mobile app access.");
                }
                if (type == UserType.SERVICE || type == UserType.PLATFORM_ADMIN) {
                    refuse("The MOMS Staff app is for hospital staff. Please use the web portal.");
                }
            }
            case PATIENT_APP, PATIENT_WEB -> {
                if (type != UserType.HEALTHCARE_USER_CONSUMER) {
                    refuse("The Swastya app is for patients. Staff sign in to the MOMS Staff app or the web portal.");
                }
            }
        }
    }

    private static void refuse(String message) {
        throw new AuthServiceException("SIGN_IN_CHANNEL_NOT_ALLOWED", HttpStatus.FORBIDDEN, message);
    }
}
