package com.itta.toggleme.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** 정기 정리 작업(@Scheduled)을 켠다. 서버가 한 대라서 작업이 중복 실행되는 것은 따로 막지 않는다. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
