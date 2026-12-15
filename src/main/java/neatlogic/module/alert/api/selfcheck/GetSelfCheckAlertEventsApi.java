package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.auth.ALERT_BASE;
import neatlogic.framework.alert.enums.AlertEventStatus;
import neatlogic.framework.auth.core.AuthAction;
import neatlogic.framework.common.constvalue.ApiParamType;
import neatlogic.framework.exception.core.ApiRuntimeException;
import neatlogic.framework.restful.annotation.*;
import neatlogic.framework.restful.constvalue.OperationTypeEnum;
import neatlogic.framework.restful.core.privateapi.PrivateApiComponentBase;
import neatlogic.framework.selfcheck.annotation.SelfCheckApi;
import neatlogic.module.alert.dao.mapper.AlertSelfCheckMapper;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 查询告警事件执行结果。 */
@Service
@SelfCheckApi(formConfig = "/neatlogic/resources/alert/selfcheck/events.json",
        stopPollingField = "terminalFailure",
        defaultScript = "return context.response.passed === true;")
@AuthAction(action = ALERT_BASE.class)
@OperationType(type = OperationTypeEnum.SEARCH)
public class GetSelfCheckAlertEventsApi extends PrivateApiComponentBase {
    @Resource
    private AlertSelfCheckMapper alertSelfCheckMapper;

    /** 返回接口标识。 */
    @Override
    public String getToken() {
        return "alert/selfcheck/events";
    }

    /** 返回接口名称。 */
    @Override
    public String getName() {
        return "查询告警事件执行结果";
    }

    /** 要求每个配置实例都执行成功，包含子插件；未触发、跳过或失败均不能通过。 */
    @Override
    @Description(desc = "按告警及事件配置ID检查插件执行状态，不检查通知送达情况")
    @Input({
            @Param(name = "alertId", type = ApiParamType.LONG, isRequired = true, desc = "正式告警ID"),
            @Param(name = "eventHandlerIdList", type = ApiParamType.JSONARRAY, isRequired = true, minSize = 1, desc = "预期执行的插件配置ID列表")
    })
    @Output({
            @Param(name = "passed", type = ApiParamType.BOOLEAN, desc = "全部预期插件是否执行成功"),
            @Param(name = "terminalFailure", type = ApiParamType.BOOLEAN, desc = "已有插件明确未成功，停止轮询"),
            @Param(name = "eventList", type = ApiParamType.JSONARRAY, desc = "插件执行状态列表")
    })
    public Object myDoService(JSONObject param) {
        JSONArray selected = param.getJSONArray("eventHandlerIdList");
        Set<Long> ids = new LinkedHashSet<>();
        for (Object id : selected) {
            try {
                ids.add(Long.valueOf(String.valueOf(id)));
            } catch (NumberFormatException e) {
                throw new ApiRuntimeException("预期插件配置ID无效");
            }
        }
        if (ids.isEmpty()) {
            throw new ApiRuntimeException("请选择预期执行的插件");
        }
        List<JSONObject> rows = alertSelfCheckMapper.listAudits(param.getLong("alertId"), new ArrayList<>(ids));
        boolean passed = true;
        boolean terminalFailure = false;
        for (JSONObject row : rows) {
            ids.remove(row.getLong("eventHandlerId"));
            String status = row.getString("status");
            String text = AlertEventStatus.getText(status);
            row.put("statusText", text);
            if (!AlertEventStatus.SUCCEED.getValue().equals(status)) {
                passed = false;
                // 仅报告状态及审计 ID，具体异常可能含有收件人和接口凭据。
                if (!AlertEventStatus.RUNNING.getValue().equals(status) && !"pending".equals(status)) {
                    // 任一审计已明确未成功，其他插件即使仍在运行也无法使全部审计成功。
                    terminalFailure = true;
                    row.put("error", text);
                }
            }
        }
        if (!ids.isEmpty()) {
            throw new ApiRuntimeException("预期插件配置已不存在：{0}", ids.toString());
        }
        JSONObject result = new JSONObject();
        result.put("passed", passed);
        result.put("terminalFailure", terminalFailure);
        result.put("eventList", rows);
        return result;
    }
}
