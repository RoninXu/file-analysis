package com.ronin.alert;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 邮件告警处理器
 * 将高级别告警发送邮件通知
 */
@Component
@ConditionalOnProperty(name = "alert.email.enabled", havingValue = "true")
public class EmailAlertHandler implements AlertManager.AlertHandler {

    private static final Logger log = LoggerFactory.getLogger(EmailAlertHandler.class);

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private AlertManager alertManager;

    @Value("${alert.email.from:noreply@fileanalysis.com}")
    private String fromEmail;

    @Value("${alert.email.to:admin@fileanalysis.com}")
    private List<String> toEmails;

    @Value("${alert.email.subject.prefix:[文件分析系统告警]}")
    private String subjectPrefix;

    @Value("${alert.email.min.level:HIGH}")
    private String minLevelStr;

    private AlertManager.AlertLevel minLevel;

    @PostConstruct
    public void init() {
        try {
            minLevel = AlertManager.AlertLevel.valueOf(minLevelStr);
            alertManager.registerAlertHandler(this);
            log.info("邮件告警处理器已注册: minLevel={}, recipients={}", minLevel, toEmails);
        } catch (Exception e) {
            log.error("初始化邮件告警处理器失败", e);
        }
    }

    @Override
    public boolean canHandle(AlertManager.Alert alert) {
        // 只处理达到最低级别的告警
        return alert.getLevel().getPriority() >= minLevel.getPriority();
    }

    @Override
    public void handle(AlertManager.Alert alert) {
        try {
            String subject = buildEmailSubject(alert);
            String content = buildEmailContent(alert);

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(toEmails.toArray(new String[0]));
            message.setSubject(subject);
            message.setText(content);

            mailSender.send(message);

            log.info("告警邮件发送成功: level={}, title={}, recipients={}", 
                    alert.getLevel(), alert.getTitle(), toEmails);

        } catch (Exception e) {
            log.error("发送告警邮件失败: alert={}", alert.getTitle(), e);
        }
    }

    @Override
    public String getName() {
        return "EmailAlertHandler";
    }

    /**
     * 构建邮件主题
     */
    private String buildEmailSubject(AlertManager.Alert alert) {
        return String.format("%s %s - %s", 
                           subjectPrefix, 
                           alert.getLevel().name(), 
                           alert.getTitle());
    }

    /**
     * 构建邮件内容
     */
    private String buildEmailContent(AlertManager.Alert alert) {
        StringBuilder content = new StringBuilder();
        
        content.append("告警详情：\n");
        content.append("==========================================\n");
        content.append("告警级别: ").append(alert.getLevel().name()).append("\n");
        content.append("告警标题: ").append(alert.getTitle()).append("\n");
        content.append("告警时间: ").append(alert.getTimestamp().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("\n");
        content.append("告警消息: ").append(alert.getMessage()).append("\n");
        
        if (!alert.getContext().isEmpty()) {
            content.append("\n上下文信息:\n");
            content.append("------------------------------------------\n");
            alert.getContext().forEach((key, value) -> {
                content.append(key).append(": ").append(value).append("\n");
            });
        }
        
        content.append("\n==========================================\n");
        content.append("此邮件由文件分析系统自动发送，请勿直接回复。\n");
        content.append("如需帮助，请联系系统管理员。");
        
        return content.toString();
    }
}