
package com.eduerp.config;

import com.eduerp.security.JwtAuthenticationFilter;
import com.eduerp.security.ApiAccessDeniedHandler;
import com.eduerp.security.ApiAuthenticationEntryPoint;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final UserDetailsService userDetailsService;
    private final ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;
    private final ApiAccessDeniedHandler apiAccessDeniedHandler;

    @Value("${app.api-docs.public:false}")
    private boolean publicApiDocs;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
                // Disable CSRF for stateless REST APIs
                .csrf(AbstractHttpConfigurer::disable)

                // Enable CORS using CorsConfigurationSource bean
                .cors(Customizer.withDefaults())

                // Authorization rules
                .authorizeHttpRequests(auth -> {

                    // Public authentication and payment webhook endpoints
                    auth.requestMatchers(
                            "/api/auth/**",
                            "/api/fees/webhooks/razorpay"
                    ).permitAll();

                    // Optional public API documentation
                    if (publicApiDocs) {
                        auth.requestMatchers(
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/api-docs/**"
                        ).permitAll();
                    }

                    // Role-based access control
                    auth.requestMatchers("/api/admin/**")
                            .hasAnyRole("ADMIN", "ADMINISTRATOR")

                            .requestMatchers("/api/teachers/**")
                            .hasAnyRole("ADMIN", "TEACHER", "ADMINISTRATOR")

                            .requestMatchers("/api/students/**")
                            .hasAnyRole(
                                    "ADMIN",
                                    "TEACHER",
                                    "STUDENT",
                                    "ADMINISTRATOR"
                            )

                            .requestMatchers("/api/reports/**")
                            .hasAnyRole("ADMIN", "ADMINISTRATOR")

                            // All remaining endpoints require authentication
                            .anyRequest().authenticated();
                })

                // Stateless JWT authentication
                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                // Custom exception handlers
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(
                                apiAuthenticationEntryPoint
                        )
                        .accessDeniedHandler(
                                apiAccessDeniedHandler
                        )
                )

                // Authentication provider
                .authenticationProvider(authenticationProvider())

                // JWT filter
                .addFilterBefore(
                        jwtAuthFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {

        DaoAuthenticationProvider authProvider =
                new DaoAuthenticationProvider();

        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());

        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config) throws Exception {

        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
