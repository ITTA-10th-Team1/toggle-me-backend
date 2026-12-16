package com.itta.toggleme.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

@SpringBootTest
class RefreshTokenCleanupSchedulerTest {

    @Autowired
    private ScheduledAnnotationBeanPostProcessor scheduledProcessor;

    @Test
    void 정리_작업이_스케줄에_등록되어_있다() {
        assertThat(scheduledProcessor.getScheduledTasks())
                .anyMatch(task -> task.toString().contains("RefreshTokenCleanupScheduler"));
    }
}
