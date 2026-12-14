package com.campusmate;

import com.campusmate.common.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * CampusMate 后端入口。
 * 服务端按用例分包：auth / user / course / post / match / application /
 * invitation / membership / message / ai / admin / job（00-architecture.md §2）。
 */
@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class CampusMateApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusMateApplication.class, args);
    }
}
