package com.tattvamedha.moms.notification.push;

/** Push is not usable (disabled, no credentials, credentials rejected). Message is safe to log; never contains keys. */
public class PushConfigurationException extends RuntimeException {
    public PushConfigurationException(String message) {
        super(message);
    }
}
