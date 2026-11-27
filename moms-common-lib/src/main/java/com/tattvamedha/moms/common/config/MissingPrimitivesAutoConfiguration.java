package com.tattvamedha.moms.common.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.DeserializationFeature;

/**
 * A request that leaves out an optional yes/no or number field reads it as false or 0 again, as before the move to
 * Jackson 3. Jackson 3 turned {@code FAIL_ON_NULL_FOR_PRIMITIVES} on by default, so a body without, for example,
 * {@code "logoutOtherDevices"} or {@code "revokeAllSessions"} was answered "The submitted details could not be read"
 * (found while testing the medication chart, whose first version had such a field). Required fields are still
 * enforced by bean validation on boxed types.
 */
@AutoConfiguration
@ConditionalOnClass(JsonMapperBuilderCustomizer.class)
public class MissingPrimitivesAutoConfiguration {

    @Bean
    JsonMapperBuilderCustomizer momsMissingPrimitivesAsDefaults() {
        return builder -> builder.disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
    }
}
