package com.tattvamedha.moms.consumer.abha;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AbhaIdentifiersTest {

    @Test
    void normalisesAndMasks() {
        assertThat(AbhaIdentifiers.normaliseNumber("12-3456-7890-1234")).isEqualTo("12345678901234");
        assertThat(AbhaIdentifiers.normaliseNumber(" ")).isNull();
        assertThat(AbhaIdentifiers.maskNumber("12345678901234")).isEqualTo("XX-XXXX-XXXX-1234");
        assertThat(AbhaIdentifiers.normaliseAddress("Ravi.K@ABDM")).isEqualTo("ravi.k@abdm");
        assertThat(AbhaIdentifiers.maskAddress("ravi.k@abdm")).isEqualTo("ra****@abdm");
        assertThat(AbhaIdentifiers.maskAddress("abc@sbx")).isEqualTo("ab***@sbx");
        assertThatThrownBy(() -> AbhaIdentifiers.normaliseNumber("1234")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> AbhaIdentifiers.normaliseAddress("ravi@")).isInstanceOf(BusinessRuleException.class);
        assertThat(AbhaIdentifiers.looksLikeNumber("12 3456 7890 1234")).isTrue();
        assertThat(AbhaIdentifiers.looksLikeAddress("Ravi")).isFalse();
    }

    @Test
    void keyedHashIsStableAndEncryptionRoundTrips() throws Exception {
        IdentifierProtector a = new IdentifierProtector("unit-test-key-material-0123456789abcdef");
        IdentifierProtector b = new IdentifierProtector("another-key-material-0123456789abcdefgh");
        assertThat(a.hash("12345678901234")).isEqualTo(a.hash("12345678901234")).hasSize(64);
        assertThat(a.hash("12345678901234")).isNotEqualTo(b.hash("12345678901234"));
        String c1 = a.encrypt("12345678901234");
        assertThat(c1).isNotEqualTo(a.encrypt("12345678901234")).doesNotContain("12345678901234");
        assertThat(a.decrypt(c1)).isEqualTo("12345678901234");
        assertThatThrownBy(() -> b.decrypt(c1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new IdentifierProtector("short")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void comparisonNeedsMoreThanOneAttribute() {
        List<AbhaLinkService.Comparison> same = AbhaLinkService.compareFacts("Ravi Kumar Reddy", "MALE", LocalDate.of(1984, 2, 10), false,
                "REDDY RAVI KUMAR", "M", 1984);
        assertThat(same).allMatch(AbhaLinkService.Comparison::matches);
        List<AbhaLinkService.Comparison> partial = AbhaLinkService.compareFacts("Ravi Reddy", "MALE", LocalDate.of(1984, 2, 10), false,
                "Ravi Kumar Reddy", "M", 1984);
        assertThat(partial.get(0).matches()).isTrue();
        List<AbhaLinkService.Comparison> firstOnly = AbhaLinkService.compareFacts("Ravi", "MALE", LocalDate.of(1984, 2, 10), false,
                "Ravi Kumar", "M", 1984);
        assertThat(firstOnly.get(0).matches()).isFalse();
        List<AbhaLinkService.Comparison> estimated = AbhaLinkService.compareFacts("Ravi Reddy", "MALE", LocalDate.of(1985, 1, 1), true,
                "Ravi Reddy", "M", 1983);
        assertThat(estimated.get(2).matches()).isTrue();
        List<AbhaLinkService.Comparison> gender = AbhaLinkService.compareFacts("Ravi Reddy", "FEMALE", LocalDate.of(1984, 1, 1), false,
                "Ravi Reddy", "M", 1984);
        assertThat(gender.get(1).matches()).isFalse();
        assertThat(AbhaLinkService.compareFacts("Ravi Reddy", "MALE", null, false, "Ravi Reddy", "M", 1984).get(2).matches()).isFalse();
    }
}
