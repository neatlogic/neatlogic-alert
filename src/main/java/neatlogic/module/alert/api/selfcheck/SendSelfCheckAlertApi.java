package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.dto.AlertTypeVo;
import neatlogic.framework.auth.core.AuthAction;
import neatlogic.framework.auth.label.MQ_MODIFY;
import neatlogic.framework.common.constvalue.ApiParamType;
import neatlogic.framework.exception.core.ApiRuntimeException;
import neatlogic.framework.mq.core.IMqHandler;
import neatlogic.framework.mq.core.MqHandlerFactory;
import neatlogic.framework.mq.core.TopicFactory;
import neatlogic.framework.mq.dao.mapper.MqSubscribeMapper;
import neatlogic.framework.mq.dao.mapper.MqTopicMapper;
import neatlogic.framework.mq.dto.MqSendResultVo;
import neatlogic.framework.mq.dto.SubscribeVo;
import neatlogic.framework.mq.dto.TopicVo;
import neatlogic.framework.restful.annotation.*;
import neatlogic.framework.restful.constvalue.OperationTypeEnum;
import neatlogic.framework.restful.core.privateapi.PrivateApiComponentBase;
import neatlogic.framework.selfcheck.annotation.SelfCheckApi;
import neatlogic.framework.selfcheck.constvalue.SelfCheckRisk;
import neatlogic.framework.selfcheck.core.SelfCheckContextHolder;
import neatlogic.module.alert.dao.mapper.AlertTypeMapper;
import neatlogic.module.alert.mq.AlertSelfCheckMarker;
import neatlogic.module.alert.mq.AlertSubscribe;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

/** 发送模拟告警消息。 */
@Service
@SelfCheckApi(formConfig = "/neatlogic/resources/alert/selfcheck/send.json",
        risk = SelfCheckRisk.EXTERNAL_EFFECT, reservedVariables = {"testId"}, sensitiveParamPathList = {"content"},
        defaultScript = "return context.response.testId != null;")
@AuthAction(action = MQ_MODIFY.class)
@OperationType(type = OperationTypeEnum.OPERATE)
public class SendSelfCheckAlertApi extends PrivateApiComponentBase {
    @Resource
    private MqSubscribeMapper mqSubscribeMapper;
    @Resource
    private MqTopicMapper mqTopicMapper;
    @Resource
    private AlertTypeMapper alertTypeMapper;

    /** 返回接口标识。 */
    @Override
    public String getToken() {
        return "alert/selfcheck/send";
    }

    /** 返回接口名称。 */
    @Override
    public String getName() {
        return "发送模拟告警消息";
    }

    /** 只允许自检执行器单次投递，发送结果不明时不做任何补发。 */
    @Override
    @Description(desc = "向所选真实 MQ 主题发送消息，可能产生生产通知和工单；在测试消息中放置 ${testId} 表示本次标识")
    @Input({
            @Param(name = "topicName", type = ApiParamType.STRING, desc = "真实 MQ 主题标识，旧场景可由订阅解析"),
            @Param(name = "subscribeId", type = ApiParamType.LONG, desc = "可选，限定告警关联的订阅ID"),
            @Param(name = "content", type = ApiParamType.STRING, isRequired = true, desc = "含 ${testId} 的测试消息模板")
    })
    @Output({
            @Param(name = "testId", type = ApiParamType.STRING, desc = "本次自检标识"),
            @Param(name = "receipt", type = ApiParamType.JSONOBJECT, desc = "消息代理回执")
    })
    public Object myDoService(JSONObject param) throws Exception {
        if (SelfCheckContextHolder.get() == null) {
            throw new ApiRuntimeException("请通过功能自检执行模拟告警");
        }
        String template = param.getString("content");
        if (!template.contains(AlertSelfCheckMarker.PLACEHOLDER)) {
            throw new ApiRuntimeException("测试消息缺少自检标识占位符");
        }
        String topicName = param.getString("topicName");
        Long subscribeId = param.getLong("subscribeId");
        SubscribeVo sub = null;
        if (subscribeId != null) {
            sub = getAlertSubscription(subscribeId);
            // 仅兼容原来只保存订阅 ID 的场景，已指定的主题不能随订阅变动而改变。
            if (!param.containsKey("topicName")) {
                topicName = sub.getTopicName();
            }
        }
        if (StringUtils.isBlank(topicName)) {
            throw new ApiRuntimeException("请选择消息队列主题");
        }
        TopicVo topic = mqTopicMapper.getTopicByName(topicName);
        if (topic == null) {
            topic = TopicFactory.getTopicByName(topicName);
        }
        if (topic == null || !topicName.equals(topic.getName()) || !Integer.valueOf(1).equals(topic.getIsActive())) {
            throw new ApiRuntimeException("消息队列主题不存在或未激活");
        }
        if (sub != null && (!topicName.equals(sub.getTopicName()) || !topic.getHandler().equals(sub.getHandler()))) {
            throw new ApiRuntimeException("所选告警订阅与消息队列主题不匹配");
        }
        IMqHandler handler = MqHandlerFactory.getMqHandler(topic.getHandler());
        if (handler == null || !handler.isEnable()) {
            throw new ApiRuntimeException("消息队列处理器不可用");
        }
        String testId = AlertSelfCheckMarker.create(subscribeId);
        MqSendResultVo receipt = handler.sendWithResult(topic.getName(), template.replace(AlertSelfCheckMarker.PLACEHOLDER, testId));
        if (receipt == null) {
            throw new ApiRuntimeException("消息发送结果未确认，请勿盲目重发");
        }
        JSONObject result = new JSONObject();
        result.put("testId", testId);
        result.put("receipt", JSONObject.toJSON(receipt));
        return result;
    }

    /** 指定订阅时确认该消费链路仍有效，直接按主题投递时不依赖消费端配置。 */
    private SubscribeVo getAlertSubscription(Long subscribeId) {
        SubscribeVo sub = mqSubscribeMapper.getSubscribeById(subscribeId);
        if (sub == null || !AlertSubscribe.class.getName().equals(sub.getClassName())
                || !Integer.valueOf(1).equals(sub.getIsActive()) || sub.getConfig() == null
                || !sub.getConfig().containsKey("adaptor") || StringUtils.isBlank(sub.getConfig().getString("alertType"))) {
            throw new ApiRuntimeException("告警订阅不存在、未激活或缺少配置");
        }
        AlertTypeVo type = alertTypeMapper.getAlertTypeByName(sub.getConfig().getString("alertType"));
        if (type == null || !Integer.valueOf(1).equals(type.getIsActive())) {
            throw new ApiRuntimeException("告警类型不存在或未激活");
        }
        return sub;
    }
}
