package com.ronin.alert;

import com.ronin.logging.StructuredLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.HashMap;
import java.util.Map;

/**
 * 日志告警处理器
 * 将告警信息记录到结构化日志中
 */
@Component
public class LogAlertHandler implements AlertManager.AlertHandler {

    private static final Logger log = LoggerFactory.getLogger(LogAlertHandler.class);

    @Autowired
    private StructuredLogger structuredLogger;

    @Autowired
    private AlertManager alertManager;

    @PostConstruct
    public void init() {
        alertManager.registerAlertHandler(this);
        log.info("日志告警处理器已注册");
    }

    @Override
    public boolean canHandle(AlertManager.Alert alert) {
        // 所有告警都可以记录到日志
        return true;
    }

    @Override
    public void handle(AlertManager.Alert alert) {
        try {
            Map<String, Object> logData = new HashMap<>();
            logData.put("alertLevel", alert.getLevel().name());
            logData.put("title", alert.getTitle());
            logData.put("message", alert.getMessage());
            logData.put("timestamp", alert.getTimestamp());
            logData.put("context", alert.getContext());
            logData.put("handler", getName());

            // 根据告警级别选择不同的日志级别
            switch (alert.getLevel()) {
                case LOW:
                case MEDIUM:
                    structuredLogger.logSystem("AlertSystem", 
                                             String.format("[%s] %s: %s", alert.getLevel(), alert.getTitle(), alert.getMessage()), 
                                             logData);
                    break;
                case HIGH:
                case CRITICAL:
                    structuredLogger.logError("AlertSystem", 
                                            String.format("[%s] %s: %s", alert.getLevel(), alert.getTitle(), alert.getMessage()), 
                                            null, logData);
                    break;
            }

            log.debug("告警已记录到日志: level={}, title={}", alert.getLevel(), alert.getTitle());

        } catch (Exception e) {
            log.error("记录告警到日志失败: alert={}", alert.getTitle(), e);
        }
    }

    @Override
    public String getName() {
        return "LogAlertHandler";
    }
}