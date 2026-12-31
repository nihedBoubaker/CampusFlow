package com.campusflow.attendance.config;

import com.campusflow.common.security.JwtAuthenticationFilter;
import com.campusflow.common.security.RestAccessDeniedHandler;
import com.campusflow.common.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint restAuthenticationEntryPoint;
    private final RestAccessDeniedHandler restAccessDeniedHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          RestAuthenticationEntryPoint restAuthenticationEntryPoint,
                          RestAccessDeniedHandler restAccessDeniedHandler) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.restAuthenticationEntryPoint = restAuthenticationEntryPoint;
        this.restAccessDeniedHandler = restAccessDeniedHandler;
    }

    @Bean
    // API sans état : JWT vérifié localement, documentation et sondes laissées publiques.
    // Saisie PROFESSOR, excuse ADMIN, mise à jour PROFESSOR/ADMIN, statistiques ADMIN/PROFESSOR ; les contrôles de propriété complètent dans AttendanceService.
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(restAuthenticationEntryPoint)
                        .accessDeniedHandler(restAccessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/actuator/**", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/attendance").hasRole("PROFESSOR")
                        .requestMatchers(HttpMethod.PUT, "/api/attendance/*/excuse").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/attendance/**").hasAnyRole("PROFESSOR", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/attendance/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/attendance").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/attendance/stats/at-risk").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/attendance/stats/**").hasAnyRole("ADMIN", "PROFESSOR")
                        .requestMatchers(HttpMethod.GET, "/api/attendance/course/**", "/api/attendance/group/**", "/api/attendance/session/**")
                        .hasAnyRole("ADMIN", "PROFESSOR")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
