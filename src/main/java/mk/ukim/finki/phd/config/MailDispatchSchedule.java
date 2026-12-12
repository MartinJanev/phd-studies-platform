package mk.ukim.finki.phd.config;

import mk.ukim.finki.phd.service.common.impl.NotificationDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * Runs the {@link NotificationDispatcher} every {@code phd.mail.dispatch.interval} (A42.8d).
 * A fixed delay, so a slow run is never overlapped by the next one. Separate from the dispatcher
 * so that {@code phd.mail.dispatch.enabled=false} turns off the timer and nothing else.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "phd.mail.dispatch.enabled", havingValue = "true", matchIfMissing = true)
public class MailDispatchSchedule implements SchedulingConfigurer {

    private final NotificationDispatcher dispatcher;
    private final MailDispatchSettings settings;

    public MailDispatchSchedule(NotificationDispatcher dispatcher, MailDispatchSettings settings) {
        this.dispatcher = dispatcher;
        this.settings = settings;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addFixedDelayTask(dispatcher::dispatchDue, settings.interval());
    }
}
