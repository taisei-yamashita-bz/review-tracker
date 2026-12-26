package com.example.reviewtracker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.example.reviewtracker.config.ClockConfig;

/** 本番で使う時計。ほかのテストは固定の時計に差し替えるため、ここで確かめる。 */
class ClockConfigTest {

    @Test
    void 今日の基準は日本時間になる() {
        try (var context = new AnnotationConfigApplicationContext(ClockConfig.class)) {
            assertThat(context.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("Asia/Tokyo"));
        }
    }
}
