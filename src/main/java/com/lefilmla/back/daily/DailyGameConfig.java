package com.lefilmla.back.daily;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ DailyGameProperties.class, ComparisonProperties.class, HintProperties.class })
class DailyGameConfig {
}
