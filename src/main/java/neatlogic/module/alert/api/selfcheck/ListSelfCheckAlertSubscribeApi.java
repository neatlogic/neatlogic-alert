package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.auth.ALERT_BASE;
import neatlogic.framework.auth.core.AuthAction;
import neatlogic.framework.common.constvalue.ApiParamType;
import neatlogic.framework.mq.dao.mapper.MqSubscribeMapper;
import neatlogic.framework.mq.dto.SubscribeVo;
import neatlogic.framework.restful.annotation.Description;
import neatlogic.framework.restful.annotation.Input;
import neatlogic.framework.restful.annotation.OperationType;
import neatlogic.framework.restful.annotation.Param;
import neatlogic.framework.restful.constvalue.OperationTypeEnum;
import neatlogic.framework.restful.core.privateapi.PrivateApiComponentBase;
import neatlogic.module.alert.mq.AlertSubscribe;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;

/** 列出自检告警订阅。 */
@Service
@AuthAction(action = ALERT_BASE.class)
@OperationType(type = OperationTypeEnum.SEARCH)
public class ListSelfCheckAlertSubscribeApi extends PrivateApiComponentBase {
    @Resource
    private MqSubscribeMapper mqSubscribeMapper;

    /** 返回接口标识。 */
    @Override
    public String getToken() {
        return "alert/selfcheck/subscribe/list";
    }

    /** 返回接口名称。 */
    @Override
    public String getName() {
        return "列出自检告警订阅";
    }

    /** 仅展示启用的告警订阅，明确真实投递主题，不返回配置报文。 */
    @Override
    @Input({@Param(name = "topicName", type = ApiParamType.STRING, desc = "消息队列主题标识")})
    @Description(desc = "按主题列出可关联的告警订阅")
    public Object myDoService(JSONObject param) {
        String topicName = param.getString("topicName");
        List<JSONObject> result = new ArrayList<>();
        for (SubscribeVo sub : mqSubscribeMapper.listActiveSubscriptions()) {
            if (AlertSubscribe.class.getName().equals(sub.getClassName())
                    && (topicName == null || topicName.equals(sub.getTopicName()))) {
                JSONObject row = new JSONObject();
                row.put("id", sub.getId().toString());
                row.put("name", sub.getName() + " / " + sub.getHandler() + " / " + sub.getTopicName());
                result.add(row);
            }
        }
        return result;
    }
}
