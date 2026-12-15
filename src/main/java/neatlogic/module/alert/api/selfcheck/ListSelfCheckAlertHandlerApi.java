package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.auth.ALERT_BASE;
import neatlogic.framework.auth.core.AuthAction;
import neatlogic.framework.common.constvalue.ApiParamType;
import neatlogic.framework.exception.core.ApiRuntimeException;
import neatlogic.framework.mq.dao.mapper.MqSubscribeMapper;
import neatlogic.framework.mq.dto.SubscribeVo;
import neatlogic.framework.restful.annotation.Description;
import neatlogic.framework.restful.annotation.Input;
import neatlogic.framework.restful.annotation.OperationType;
import neatlogic.framework.restful.annotation.Param;
import neatlogic.framework.restful.constvalue.OperationTypeEnum;
import neatlogic.framework.restful.core.privateapi.PrivateApiComponentBase;
import neatlogic.module.alert.dao.mapper.AlertSelfCheckMapper;
import neatlogic.module.alert.mq.AlertSubscribe;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;

/** 列出自检告警事件插件。 */
@Service
@AuthAction(action = ALERT_BASE.class)
@OperationType(type = OperationTypeEnum.SEARCH)
public class ListSelfCheckAlertHandlerApi extends PrivateApiComponentBase {
    @Resource
    private MqSubscribeMapper mqSubscribeMapper;
    @Resource
    private AlertSelfCheckMapper alertSelfCheckMapper;

    /** 返回接口标识。 */
    @Override
    public String getToken() {
        return "alert/selfcheck/handler/list";
    }

    /** 返回接口名称。 */
    @Override
    public String getName() {
        return "列出自检告警事件插件";
    }

    /** 在订阅对应的告警类型内动态检索插件，按已选 ID 回显时也沿用相同范围。 */
    @Override
    @Description(desc = "列出告警类型下的事件插件配置")
    @Input({
            @Param(name = "subscribeId", type = ApiParamType.LONG, desc = "告警订阅ID"),
            @Param(name = "keyword", type = ApiParamType.STRING, desc = "common.keyword"),
            @Param(name = "defaultValue", type = ApiParamType.JSONARRAY, desc = "已选事件插件配置ID列表")
    })
    public Object myDoService(JSONObject param) {
        String type = null;
        if (param.getLong("subscribeId") != null) {
            SubscribeVo sub = mqSubscribeMapper.getSubscribeById(param.getLong("subscribeId"));
            if (sub == null || !AlertSubscribe.class.getName().equals(sub.getClassName()) || sub.getConfig() == null
                    || StringUtils.isBlank(sub.getConfig().getString("alertType"))) {
                throw new ApiRuntimeException("告警订阅配置无效");
            }
            type = sub.getConfig().getString("alertType");
        }
        List<Long> ids = null;
        if (param.getJSONArray("defaultValue") != null) {
            ids = param.getJSONArray("defaultValue").toJavaList(Long.class);
        }
        return alertSelfCheckMapper.listHandlers(type, StringUtils.trimToNull(param.getString("keyword")), ids);
    }
}
