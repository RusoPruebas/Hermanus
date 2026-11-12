package es.hermanus.comun.seguridad;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Seguridad de la API para una SPA servida desde el mismo dominio:
 * <ul>
 *   <li>Sesión en servidor con cookie httpOnly (JavaScript no puede leerla).</li>
 *   <li>CSRF con cookie XSRF-TOKEN + cabecera X-XSRF-TOKEN (configuración SPA).</li>
 *   <li>Sin redirecciones a páginas de login: la API responde 401/403 y el
 *       frontend decide qué mostrar.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SeguridadConfig {

    @Bean
    SecurityFilterChain cadenaSeguridad(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(peticiones -> peticiones
                .requestMatchers("/api/auth/csrf", "/api/auth/login", "/actuator/health").permitAll()
                .anyRequest().authenticated())
            .csrf(csrf -> csrf.spa())
            .exceptionHandling(errores -> errores
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .logout(logout -> logout
                .logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /** Hashes con prefijo de algoritmo ({bcrypt}...): permite cambiar de algoritmo en el futuro sin romper los existentes. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Usa nuestro UsuarioDetailsService + el PasswordEncoder de arriba. */
    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuracion) throws Exception {
        return configuracion.getAuthenticationManager();
    }

    /** Dónde se guarda el usuario autenticado entre peticiones: en la sesión HTTP. */
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
}
