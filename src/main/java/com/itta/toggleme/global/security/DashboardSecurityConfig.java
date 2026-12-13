package com.itta.toggleme.global.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;

@Configuration
public class DashboardSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain dashboardSecurityFilterChain(
            HttpSecurity http,
            PasswordEncoder passwordEncoder,
            @Value("${admin.dashboard.username:}") String username,
            @Value("${admin.dashboard.password:}") String password,
            @Value("${admin.metrics.username:}") String metricsUsername,
            @Value("${admin.metrics.password:}") String metricsPassword
    ) throws Exception {
        List<UserDetails> users = new ArrayList<>();
        boolean dashboardAccountSet = StringUtils.hasText(username) && StringUtils.hasText(password);
        if (dashboardAccountSet) {
            users.add(User.withUsername(username)
                    .password(passwordEncoder.encode(password))
                    .roles("DASHBOARD")
                    .build());
        }
        // Grafana Cloud 스크랩 전용 계정. 지표만 가져갈 수 있어서 관리자 비밀번호를 바꿔도 수집이 끊기지 않는다
        if (StringUtils.hasText(metricsUsername) && StringUtils.hasText(metricsPassword)) {
            users.add(User.withUsername(metricsUsername)
                    .password(passwordEncoder.encode(metricsPassword))
                    .roles("METRICS")
                    .build());
        }

        List<String> paths = new ArrayList<>(List.of("/admin.html", "/api/v1/admin/dashboard",
                "/api/v1/admin/dashboard/recent-errors", "/actuator/prometheus"));
        // 관리자 계정이 있는 환경(운영)에서는 swagger도 관리자만 본다. 계정이 없는 로컬은 기본 체인에서 그대로 열린다
        if (dashboardAccountSet) {
            paths.addAll(List.of("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"));
        }

        http
                .securityMatcher(paths.toArray(String[]::new))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/prometheus").hasAnyRole("DASHBOARD", "METRICS")
                        .anyRequest().hasRole("DASHBOARD"))
                .httpBasic(Customizer.withDefaults())
                .userDetailsService(new InMemoryUserDetailsManager(users))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        return http.build();
    }
}
