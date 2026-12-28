package com.footballstats.backend.config;

import com.footballstats.backend.security.JsonAccessDeniedHandler;
import com.footballstats.backend.security.JsonAuthEntryPoint;
import com.footballstats.backend.security.PasswordChangeRequiredFilter;
import com.footballstats.backend.security.JwtAuthenticationFilter;
import com.footballstats.backend.security.ApiAccessRuleFilter;
import com.footballstats.backend.security.ApiRequestLoggingFilter;
import com.footballstats.backend.security.AuthRateLimitFilter;
import com.footballstats.backend.security.SecurityHeadersFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    // Keep the read surface explicit. New endpoints require an account by default.
    private static final String[] PUBLIC_READS = {
        "/api/notifications/public", "/api/hall-of-fame", "/api/discipline",
        "/api/league/overview", "/api/league/regulations", "/api/search", "/api/calendar", "/api/calendar.ics",
        "/api/teams", "/api/teams/{id:[0-9]+}", "/api/teams/{id:[0-9]+}/players",
        "/api/teams/{team:[0-9]+}/seasons/{season:[0-9]+}/roster",
        "/api/players", "/api/players/{id:[0-9]+}", "/api/players/{id:[0-9]+}/history",
        "/api/tours", "/api/tours/matches", "/api/tours/{id:[0-9]+}/matches",
        "/api/matches/{id:[0-9]+}", "/api/matches/{id:[0-9]+}/protocol/pdf",
        "/api/seasons", "/api/seasons/{id:[0-9]+}/overview", "/api/seasons/{id:[0-9]+}/transfers",
        "/api/seasons/{id:[0-9]+}/player-stats", "/api/seasons/{id:[0-9]+}/regulation/pdf",
        "/api/seasons/{id:[0-9]+}/competitions", "/api/competitions/{id:[0-9]+}/regulation/pdf",
        "/api/seasons/{season:[0-9]+}/competitions/{id:[0-9]+}/roster",
        "/api/seasons/{season:[0-9]+}/competitions/{id:[0-9]+}/player-stats"
    };

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Локальный userDetailsService не используется.");
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
        HttpSecurity http,
        SecurityHeadersFilter securityHeadersFilter,
        JwtAuthenticationFilter jwtAuthenticationFilter,
        AuthRateLimitFilter authRateLimitFilter,
        PasswordChangeRequiredFilter passwordChangeRequiredFilter,
        ApiAccessRuleFilter apiAccessRuleFilter,
        ApiRequestLoggingFilter apiRequestLoggingFilter,
        JsonAuthEntryPoint jsonAuthEntryPoint,
        JsonAccessDeniedHandler jsonAccessDeniedHandler
    ) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .cors(Customizer.withDefaults())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(handler -> handler
                .authenticationEntryPoint(jsonAuthEntryPoint)
                .accessDeniedHandler(jsonAccessDeniedHandler)
            )
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login", "/api/auth/guest", "/api/auth/refresh", "/api/auth/logout", "/api/auth/password-reset/request", "/api/auth/password-reset/complete").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/change-password").authenticated()
                .requestMatchers("/api/account", "/api/account/**").authenticated()
                .requestMatchers("/api/health", "/api/health/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/notifications/*/read",
                    "/api/notifications/*/acknowledge", "/api/notifications/read-all")
                    .hasAnyRole("USER", "TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.GET, PUBLIC_READS).permitAll()
                .requestMatchers(HttpMethod.HEAD, PUBLIC_READS).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/me", "/api/admin/access/me").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/**").hasAnyRole("USER", "TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.HEAD, "/api/**").hasAnyRole("USER", "TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.POST, "/api/**").hasAnyRole("TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.PUT, "/api/**").hasAnyRole("TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.PATCH, "/api/**").hasAnyRole("TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .requestMatchers(HttpMethod.DELETE, "/api/**").hasAnyRole("TEAM_REP", "SUPER_ADMIN", "REFEREE")
                .anyRequest().permitAll()
            )
            .addFilterBefore(securityHeadersFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(authRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(passwordChangeRequiredFilter, JwtAuthenticationFilter.class)
            .addFilterAfter(apiAccessRuleFilter, JwtAuthenticationFilter.class)
            .addFilterAfter(apiRequestLoggingFilter, ApiAccessRuleFilter.class);

        return http.build();
    }
}
