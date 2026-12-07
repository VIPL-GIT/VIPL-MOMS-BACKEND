package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * Lets the SMTP TLS connection trust the Windows certificate store as well as the JDK's own list.
 * <p>
 * On Windows, antivirus or a network filter that scans secure mail presents its own certificate for smtp.gmail.com.
 * Windows trusts it (the product installed its root there), the JDK does not, and every email fails with
 * "PKIX path building failed". Nothing is switched off: the chain must still lead to a root trusted by the JDK or by
 * Windows, and the server name is still checked (mail.smtp.ssl.checkserveridentity). The same socket factory is used
 * for STARTTLS (port 587) and for SMTPS (port 465).
 * <p>
 * moms.notification.providers.email.trust-store: auto (default: windows on Windows, jdk elsewhere), windows, jdk.
 */
@Component
public class SmtpTrustConfigurer implements SmartInitializingSingleton {
    private static final Logger log = LoggerFactory.getLogger(SmtpTrustConfigurer.class);
    static final String WINDOWS_STORE = "Windows-ROOT";

    private final ObjectProvider<JavaMailSender> mailSenders;
    private final NotificationProperties properties;
    private final String osName;

    @Autowired
    public SmtpTrustConfigurer(ObjectProvider<JavaMailSender> mailSenders, NotificationProperties properties) {
        this(mailSenders, properties, System.getProperty("os.name", ""));
    }

    SmtpTrustConfigurer(ObjectProvider<JavaMailSender> mailSenders, NotificationProperties properties, String osName) {
        this.mailSenders = mailSenders;
        this.properties = properties;
        this.osName = osName;
    }

    /** True when the Windows certificate store should be trusted as well as the JDK's list. */
    static boolean useWindowsStore(String mode, String osName) {
        String m = mode == null ? "auto" : mode.trim().toLowerCase(Locale.ROOT);
        return switch (m) {
            case "windows" -> true;
            case "jdk", "default", "" -> false;
            default -> osName != null && osName.toLowerCase(Locale.ROOT).startsWith("windows");
        };
    }

    @Override
    public void afterSingletonsInstantiated() {
        var email = properties.getProviders().getEmail();
        if (!email.isEnabled() || !(mailSenders.getIfAvailable() instanceof JavaMailSenderImpl sender)) {
            return;
        }
        if (!useWindowsStore(email.getTrustStore(), osName)) {
            log.info("SMTP TLS trusts the JDK certificate list (trust-store={})", email.getTrustStore());
            return;
        }
        try {
            KeyStore windows = KeyStore.getInstance(WINDOWS_STORE);
            windows.load(null, null);
            SSLSocketFactory factory = socketFactory(List.of(trustManager(null), trustManager(windows)));
            apply(sender, factory);
            log.info("SMTP TLS trusts the JDK certificate list and the Windows certificate store (trust-store={})",
                    email.getTrustStore());
        } catch (Exception ex) {
            log.warn("SMTP TLS: the Windows certificate store could not be used ({}); the JDK certificate list stays in use",
                    ex.toString());
        }
    }

    /** Sets the socket factory for both SMTP and SMTPS; replacing the properties also drops any cached mail session. */
    static void apply(JavaMailSenderImpl sender, SSLSocketFactory factory) {
        Properties props = new Properties();
        props.putAll(sender.getJavaMailProperties());
        props.put("mail.smtp.ssl.socketFactory", factory);
        props.put("mail.smtps.ssl.socketFactory", factory);
        sender.setJavaMailProperties(props);
    }

    static X509TrustManager trustManager(KeyStore store) throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(store); // null = the JDK's default cacerts
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager x) return x;
        }
        throw new IllegalStateException("No X509TrustManager available");
    }

    static SSLSocketFactory socketFactory(List<X509TrustManager> managers) throws Exception {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {new AnyOfTrustManager(managers)}, null);
        return context.getSocketFactory();
    }

    /** Accepts a server chain when at least one of the given trust managers accepts it; otherwise fails as the first did. */
    static final class AnyOfTrustManager implements X509TrustManager {
        private final List<X509TrustManager> managers;

        AnyOfTrustManager(List<X509TrustManager> managers) {
            this.managers = List.copyOf(managers);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException first = null;
            for (X509TrustManager m : managers) {
                try {
                    m.checkServerTrusted(chain, authType);
                    return;
                } catch (CertificateException ex) {
                    if (first == null) first = ex;
                }
            }
            throw first != null ? first : new CertificateException("No trust manager configured");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            CertificateException first = null;
            for (X509TrustManager m : managers) {
                try {
                    m.checkClientTrusted(chain, authType);
                    return;
                } catch (CertificateException ex) {
                    if (first == null) first = ex;
                }
            }
            throw first != null ? first : new CertificateException("No trust manager configured");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> all = new ArrayList<>();
            for (X509TrustManager m : managers) all.addAll(List.of(m.getAcceptedIssuers()));
            return all.toArray(new X509Certificate[0]);
        }
    }
}
