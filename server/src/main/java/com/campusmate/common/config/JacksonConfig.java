package com.campusmate.common.config;

import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.TimeZone;

/**
 * 时间序列化契约（03-api-permissions-events.md §1）：
 * 输出 ISO-8601 带时区，如 2026-12-20T23:59:59+08:00；
 * 解析容忍带/不带毫秒与偏移量（前端可能只传本地时间）。
 */
@Configuration
public class JacksonConfig {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer campusMateJacksonCustomizer() {
        DateTimeFormatter write = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZONE);
        DateTimeFormatter read = new DateTimeFormatterBuilder()
                .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                .optionalStart().appendOffsetId().optionalEnd()
                .toFormatter();

        return builder -> {
            builder.timeZone(TimeZone.getTimeZone(ZONE));
            builder.serializers(new LocalDateTimeSerializer(write));
            builder.deserializers(new LocalDateTimeDeserializer(read));
        };
    }
}
