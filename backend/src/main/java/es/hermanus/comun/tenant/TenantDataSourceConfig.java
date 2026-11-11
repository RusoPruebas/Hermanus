package es.hermanus.comun.tenant;

import javax.sql.DataSource;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Sustituye el DataSource que crea Spring Boot por su versión
 * {@link TenantAwareDataSource}, sin tener que configurar el pool a mano.
 */
@Configuration(proxyBeanMethods = false)
class TenantDataSourceConfig {

    // static: los BeanPostProcessor se crean antes que el resto de beans.
    @Bean
    static BeanPostProcessor envolverDataSourceConHermandad() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String nombre) {
                if (bean instanceof DataSource dataSource
                        && !(bean instanceof TenantAwareDataSource)) {
                    return new TenantAwareDataSource(dataSource);
                }
                return bean;
            }
        };
    }
}
