package com.figureerp.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * 跨域配置：开发期前端跑在 5173，后端跑在 8080，必须放行。
 * <p>
 * 允许的源在 application.yml 的 app.cors.allowed-origin-patterns 里配，多个用逗号分隔，
 * 支持 {@code *} 通配（如 {@code http://192.168.*:*}，端口也能通配）。
 * <p>
 * 为什么用「模式」而不是精确源：浏览器对**同源 POST 也会带 Origin 头**，而 Vite 的 /api
 * 代理会把该头原样转给 8080。用本机 IP（{@code http://192.168.x.x:5173}）或手机打开前端时，
 * Origin 就是那个 IP，精确白名单会让 Spring 直接判「Invalid CORS request」并返回 HTTP 403，
 * 表现就是「页面能开，但登录 / 任何保存请求一直 403」。用模式可以把整个局域网段一次放行，
 * 端口也一并不锁定（5173 被占用时 Vite 会顺延端口，写死端口同样会 403）。
 */
@Configuration
public class CorsConfig {

    @Value("${app.cors.allowed-origin-patterns:http://localhost:*,http://127.0.0.1:*}")
    private String allowedOriginPatterns;

    @Bean
    public WebMvcConfigurer corsConfigurer() {
        String[] patterns = Arrays.stream(allowedOriginPatterns.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                registry.addMapping("/**")
                        // 必须用 allowedOriginPatterns：allowCredentials(true) 下 allowedOrigins("*") 会被 Spring 拒绝
                        .allowedOriginPatterns(patterns)
                        .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                        .allowedHeaders("*")
                        .exposedHeaders("Authorization")
                        .allowCredentials(true)
                        .maxAge(3600);
            }
        };
    }
}
