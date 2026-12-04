package com.marketplace.compatibility.rules;

import tools.jackson.databind.json.JsonMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;

@Configuration
public class RuleConfiguration {

    @Bean
    RuleSet ruleSet() {
        try (InputStream input = new ClassPathResource("compatibility-rules.json").getInputStream()) {
            return JsonMapper.builder().build().readValue(input, RuleSet.class);
        } catch (IOException exception) {
            throw new IllegalStateException("no se pudieron cargar las reglas de compatibilidad",
                    exception);
        }
    }
}
