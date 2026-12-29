package br.com.fluxocaixa.lancamentos.infrastructure.config;

import br.com.fluxocaixa.lancamentos.infrastructure.web.ErrosDeSeguranca;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SegurancaConfig {

    @Bean
    SecurityFilterChain filtros(HttpSecurity http, ErrosDeSeguranca erros) throws Exception {
        return http
                // API sem cookies nem sessão: não há credencial ambiente para um CSRF explorar.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        // Sem isto, um erro 500 seria reavaliado em /error e chegaria ao cliente como 401/403.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // A porta de gestão não é publicada fora da rede interna.
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/lancamentos/**")
                            .hasAuthority("SCOPE_lancamentos.escrita")
                        .requestMatchers(HttpMethod.GET, "/api/v1/lancamentos/**")
                            .hasAuthority("SCOPE_lancamentos.leitura")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(erros).accessDeniedHandler(erros))
                .exceptionHandling(e -> e.authenticationEntryPoint(erros).accessDeniedHandler(erros))
                .build();
    }
}
