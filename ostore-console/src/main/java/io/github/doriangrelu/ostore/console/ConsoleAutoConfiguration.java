/*
 * Copyright 2026 the OStore contributors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.doriangrelu.ostore.console;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sert la console sous {@value ConsoleWebMvcConfigurer#PATH} quand {@code ostore.console.enabled} vaut {@code true}
 * (désactivée par défaut). Sécurité active, l'administrateur s'y connecte par code d'autorisation, configuré par le
 * serveur (ADR-0008 §4). Désactivée, {@code /console/**} répond {@code 404}.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(WebMvcConfigurer.class)
@ConditionalOnBooleanProperty("ostore.console.enabled")
public class ConsoleAutoConfiguration {

    @Bean
    WebMvcConfigurer ostoreConsoleResources() {
        return new ConsoleWebMvcConfigurer();
    }

    @Bean
    FilterRegistrationBean<ConsoleSecurityHeadersFilter> ostoreConsoleSecurityHeaders() {
        var registration = new FilterRegistrationBean<>(new ConsoleSecurityHeadersFilter());
        registration.addUrlPatterns(ConsoleWebMvcConfigurer.PATH, ConsoleWebMvcConfigurer.PATH + "/*");
        return registration;
    }
}
