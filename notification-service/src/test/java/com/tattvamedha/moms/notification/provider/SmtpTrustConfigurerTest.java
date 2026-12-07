package com.tattvamedha.moms.notification.provider;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509TrustManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class SmtpTrustConfigurerTest {

    /** Local QA 5 Dec 2026: Gmail SMTP failed with "PKIX path building failed" on a Windows machine. */
    @Test
    void windowsStoreIsUsedOnWindowsByDefaultAndNeverWhenJdkIsChosen() {
        assertTrue(SmtpTrustConfigurer.useWindowsStore("auto", "Windows 11"));
        assertTrue(SmtpTrustConfigurer.useWindowsStore(null, "Windows Server 2022"));
        assertFalse(SmtpTrustConfigurer.useWindowsStore("auto", "Linux"));
        assertTrue(SmtpTrustConfigurer.useWindowsStore("windows", "Linux"));
        assertFalse(SmtpTrustConfigurer.useWindowsStore("jdk", "Windows 11"));
        assertFalse(SmtpTrustConfigurer.useWindowsStore("", "Windows 11"));
    }

    @Test
    void aChainIsAcceptedWhenAnyStoreTrustsItAndRefusedWhenNoneDoes() throws Exception {
        X509TrustManager refuses = stub(false);
        X509TrustManager accepts = stub(true);
        var either = new SmtpTrustConfigurer.AnyOfTrustManager(List.of(refuses, accepts));
        assertDoesNotThrow(() -> either.checkServerTrusted(new X509Certificate[0], "RSA"));

        var neither = new SmtpTrustConfigurer.AnyOfTrustManager(List.of(refuses, stub(false)));
        CertificateException ex = assertThrows(CertificateException.class, () -> neither.checkServerTrusted(new X509Certificate[0], "RSA"));
        assertEquals("refused", ex.getMessage());
    }

    @Test
    void theSocketFactoryIsSetForSmtpAndSmtpsAndOtherMailSettingsStay() throws Exception {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.getJavaMailProperties().setProperty("mail.smtp.starttls.required", "true");
        sender.getJavaMailProperties().setProperty("mail.smtp.ssl.checkserveridentity", "true");
        SSLSocketFactory factory = SmtpTrustConfigurer.socketFactory(List.of(SmtpTrustConfigurer.trustManager(null)));

        SmtpTrustConfigurer.apply(sender, factory);

        assertSame(factory, sender.getJavaMailProperties().get("mail.smtp.ssl.socketFactory"));
        assertSame(factory, sender.getJavaMailProperties().get("mail.smtps.ssl.socketFactory"));
        assertEquals("true", sender.getJavaMailProperties().getProperty("mail.smtp.starttls.required"));
        assertEquals("true", sender.getJavaMailProperties().getProperty("mail.smtp.ssl.checkserveridentity"));
        assertSame(factory, sender.getSession().getProperties().get("mail.smtp.ssl.socketFactory"));
    }

    @Test
    void jdkModeLeavesTheMailSenderUntouched() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        NotificationProperties props = new NotificationProperties();
        props.getProviders().getEmail().setEnabled(true);
        props.getProviders().getEmail().setTrustStore("jdk");
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("mailSender", sender);

        new SmtpTrustConfigurer(beans.getBeanProvider(JavaMailSender.class), props, "Windows 11").afterSingletonsInstantiated();

        assertFalse(sender.getJavaMailProperties().containsKey("mail.smtp.ssl.socketFactory"));
    }

    @Test
    void certificateFailuresGetAPlainHint() {
        assertTrue(EmailNotificationProvider.hint("SSLHandshakeException: PKIX path building failed: x").contains("Windows certificate store"));
        assertTrue(EmailNotificationProvider.hint("AuthenticationFailedException: 535-5.7.8").contains("App Password"));
        assertEquals("", EmailNotificationProvider.hint("SocketTimeoutException: Read timed out"));
    }

    private static X509TrustManager stub(boolean accept) {
        return new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException { check(); }
            @Override public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException { check(); }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            private void check() throws CertificateException { if (!accept) throw new CertificateException("refused"); }
        };
    }
}
