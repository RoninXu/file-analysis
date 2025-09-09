package com.ronin.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Value("${spring.application.name:file-analysis-system}")
    private String applicationName;

    @Value("${server.port:8080}")
    private String serverPort;

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title(applicationName + " API文档")
                        .description("""
                                大文件Excel处理分析系统API文档
                                
                                ## 主要功能
                                - 文件分片上传到AWS S3
                                - Excel文件解析和数据处理
                                - 基于规则引擎的数据加工
                                - 任务进度实时查询
                                - 批量数据存储
                                
                                ## 业务流程
                                1. 前端分片上传Excel文件
                                2. 后端存储到S3并触发解析任务
                                3. 流式解析Excel并推送到Kafka
                                4. 消费者使用规则引擎处理数据
                                5. 批量存储处理结果到数据库
                                6. 提供实时进度查询接口
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("开发团队")
                                .email("dev-team@company.com")
                                .url("https://github.com/company/file-analysis"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:" + serverPort)
                                .description("开发环境"),
                        new Server()
                                .url("https://api-test.company.com")
                                .description("测试环境"),
                        new Server()
                                .url("https://api.company.com")
                                .description("生产环境")
                ));
    }
}