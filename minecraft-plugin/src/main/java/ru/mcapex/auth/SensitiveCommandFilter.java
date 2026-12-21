package ru.mcapex.auth;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/** WindSpigot logs raw commands before PlayerCommandPreprocessEvent. */
public final class SensitiveCommandFilter extends AbstractFilter {
    private static final Pattern LOGIN = Pattern.compile("(?i)\\bissued server command:\\s*/(?:login|l|apexauth:login)(?:\\s|$)");
    private final List<LoggerConfig> loggers = new ArrayList<>();
    public static SensitiveCommandFilter install() {
        SensitiveCommandFilter filter = new SensitiveCommandFilter();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        filter.loggers.add(context.getConfiguration().getRootLogger());
        for (LoggerConfig logger : context.getConfiguration().getLoggers().values()) {
            if (!filter.loggers.contains(logger)) filter.loggers.add(logger);
        }
        for (LoggerConfig logger : filter.loggers) logger.addFilter(filter);
        return filter;
    }
    @Override public Result filter(LogEvent event) {
        String message = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
        return LOGIN.matcher(message).find() ? Result.DENY : Result.NEUTRAL;
    }
    public void remove() { for (LoggerConfig logger : loggers) logger.removeFilter(this); }
}
