package mz.nodi.push;

import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class Schedulers {
    @Bean("pushScheduler")
    ThreadPoolTaskScheduler pushScheduler() { return new ThreadPoolTaskScheduler(); }

    @Bean("taskScheduler")
    @Primary
    ThreadPoolTaskScheduler taskScheduler() { return new ThreadPoolTaskScheduler(); }
}
