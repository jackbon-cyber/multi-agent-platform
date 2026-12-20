// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\MultiAgentPlatformApplication.java
package com.example.border.map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 多智能体平台启动入口。
 *
 * <p>平台面向开发者，默认不装配任何业务本体能力；本体以可选插件形式接入，
 * 因此这里的自动装配范围只包含本工程与上游智能体运行时。</p>
 */
@SpringBootApplication
public class MultiAgentPlatformApplication {

    /**
     * 进程入口。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(MultiAgentPlatformApplication.class, args);
    }
}
