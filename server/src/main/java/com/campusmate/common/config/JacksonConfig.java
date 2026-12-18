package com.campusmate.common.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;

/**
 * 时间序列化契约（03-api-permissions-events.md §1）：
 * 输出 ISO-8601 带时区，如 2026-12-20T23:59:59+08:00；服务端统一按 Asia/Shanghai 处理。
 * 注意：
 * - LocalDateTime 没有偏移字段，直接套 XXX 模式会抛 Unsupported field: OffsetSeconds，
 *   必须先转成 Asia/Shanghai 的 OffsetDateTime 再格式化（2026-12-17 冒烟测试发现）；
 * - 注册用 serializerByType 显式指定类型，避免 builder.serializers() 的类型推断失败。
 */
@Configuration
public class JacksonConfig {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer campusMateJacksonCustomizer() {
        DateTimeFormatter read = new DateTimeFormatterBuilder()
                .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                .optionalStart().appendOffsetId().optionalEnd()
                .toFormatter();

        return builder -> {
            builder.timeZone(java.util.TimeZone.getTimeZone(ZONE));
            builder.serializerByType(LocalDateTime.class, new AsiaShanghaiLocalDateTimeSerializer());
            builder.deserializers(new LocalDateTimeDeserializer(read));
        };
    }

    /**
     * LocalDateTime → "2026-12-20T23:59:59+08:00"（按 Asia/Shanghai 附加偏移；毫秒省略，与契约示例一致）。
     */
    public static class AsiaShanghaiLocalDateTimeSerializer extends JsonSerializer<LocalDateTime> {

        private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            gen.writeString(FORMAT.format(value.atOffset(ZoneOffset.ofHours(8))));
        }
    }
}
