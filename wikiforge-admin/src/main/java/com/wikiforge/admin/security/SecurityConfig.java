package com.wikiforge.admin.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 鉴权链路（JWT + RBAC）——如实定位：**工程化储备模块**。
 * 单人项目用内存用户（4 个演示角色）；多用户时换 DB 实现，接口与规则不变。
 *
 * 角色分级：READER(读) < CONTRIBUTOR(喂料/提问) < REVIEWER(审核发布) < ADMIN(演练/管理)
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtService jwtService;

    public SecurityConfig(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    /** 过滤器由安全配置注册（不走组件扫描，切片测试才干净） */
    @Bean
    public JwtAuthFilter jwtAuthFilter() {
        return new JwtAuthFilter(jwtService);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // 静态资源与登录放行
                        .requestMatchers("/", "/index.html", "/favicon.ico", "/assets/**").permitAll()
                        .requestMatchers("/api/auth/**", "/api/ping").permitAll()
                        // 读操作：登录即可
                        .requestMatchers(HttpMethod.GET, "/api/**").hasAnyRole("READER", "CONTRIBUTOR", "REVIEWER", "ADMIN")
                        // 喂料 / 提问 / 建页 / 评测（评测会烧 token，不能给只读角色）
                        .requestMatchers(HttpMethod.POST, "/api/ingest", "/api/ingest/text",
                                "/api/query", "/api/query/fileback", "/api/query/reindex", "/api/pages",
                                "/api/eval/**")
                        .hasAnyRole("CONTRIBUTOR", "REVIEWER", "ADMIN")
                        // 审核（发布/驳回/重试）与 lint 处置：审核员
                        .requestMatchers("/api/ingest/*/confirm", "/api/ingest/*/reject", "/api/ingest/*/retry",
                                "/api/lint/run", "/api/lint/issues/*/close", "/api/pages/*/rollback", "/api/pages/*")
                        .hasAnyRole("REVIEWER", "ADMIN")
                        // 混沌演练：管理员
                        .requestMatchers("/api/ingest/drill/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> {
                    res.setStatus(401);
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().write("{\"code\":401,\"message\":\"未登录或令牌无效\",\"data\":null,\"success\":false}");
                }))
                .addFilterBefore(jwtAuthFilter(), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** 演示用户（内存版）：admin/reviewer/contributor/reader——开发口令，生产必换 */
    @Bean
    public UserDetailsService userDetailsService(PasswordEncoder encoder) {
        return new InMemoryUserDetailsManager(
                User.withUsername("admin").password(encoder.encode("admin123")).roles("ADMIN").build(),
                User.withUsername("reviewer").password(encoder.encode("review123")).roles("REVIEWER").build(),
                User.withUsername("contributor").password(encoder.encode("contrib123")).roles("CONTRIBUTOR").build(),
                User.withUsername("reader").password(encoder.encode("read123")).roles("READER").build());
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** 登录口用的认证管理器（包装 UserDetailsService + PasswordEncoder） */
    @Bean
    public AuthenticationManager authenticationManager(
            org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }
}
