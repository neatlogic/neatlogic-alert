package neatlogic.module.alert.mq;

import neatlogic.framework.util.UuidUtil;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 通过订阅和本次随机标识关联真实 MQ 消息，不依赖转换插件或告警唯一键规则。 */
public final class AlertSelfCheckMarker {
    public static final String PLACEHOLDER = "${testId}";
    private static final String PREFIX = "NLSC_";
    private static final Pattern MARKER = Pattern.compile("NLSC_(?:([0-9]{1,19})_)?[0-9a-f]{32}");

    private AlertSelfCheckMarker() {
    }

    /** 仅按主题发送时生成独立随机标识，指定订阅时限定关联范围。 */
    public static String create(Long subscribeId) {
        if (subscribeId == null) {
            return PREFIX + UuidUtil.randomUuid();
        }
        return PREFIX + subscribeId + "_" + UuidUtil.randomUuid();
    }

    /** 普通消息不做正则匹配，原始内容保持不变。 */
    public static String extract(Long subscribeId, String content) {
        if (!content.contains(PREFIX)) {
            return null;
        }
        Matcher matcher = MARKER.matcher(content);
        while (matcher.find()) {
            if (matcher.group(1) == null || matcher.group(1).equals(String.valueOf(subscribeId))) {
                return matcher.group();
            }
        }
        return null;
    }
}
