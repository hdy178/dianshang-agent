package com.macro.mall.portal.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务相关配置
 * Created by macro on 2019/4/8.
 */
@Configuration
@EnableScheduling
@Profile("!local")
public class SpringTaskConfig {
}
