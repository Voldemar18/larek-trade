package com.larek.trade.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI gameOpenApi() {
        return new OpenAPI().info(new Info()
                .title("От ларька до торговой сети API")
                .version("1.0.0")
                .description("REST API 3D-экономической игры: город, магазины, склад, продажи, финансы, автоматизация.")
                .contact(new Contact().name("Larek Trade")));
    }
}