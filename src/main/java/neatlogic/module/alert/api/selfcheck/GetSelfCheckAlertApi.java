package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.auth.ALERT_BASE;
import neatlogic.framework.alert.enums.AlertOriginStatus;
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
import java.util.List;

/** 查询模拟告警。 */
@Service
@SelfCheckApi(formConfig = "/neatlogic/resources/alert/selfcheck/query.json",
        defaultScript = "return context.response.alertId != null;")
@AuthAction(action = ALERT_BASE.class)
@OperationType(type = OperationTypeEnum.SEARCH)
public class GetSelfCheckAlertApi extends PrivateApiComponentBase {
    @Resource
    private AlertSelfCheckMapper alertSelfCheckMapper;

    /** 返回接口标识。 */
    @Override
    public String getToken() {
        return "alert/selfcheck/query";
    }

    /** 返回接口名称。 */
    @Override
    public String getName() {
        return "查询模拟告警";
    }

    /** 先观察原始告警，再以同一 ID 确认正式告警落库，禁止通过标题或唯一键匹配历史告警。 */
    @Override
    @Description(desc = "按本次自检标识查询原始及正式告警，未生成时可轮询")
    @Input({@Param(name = "testId", type = ApiParamType.STRING, isRequired = true, desc = "本次自检标识")})
    @Output({
            @Param(name = "originId", type = ApiParamType.STRING, desc = "原始告警ID"),
            @Param(name = "originStatus", type = ApiParamType.STRING, desc = "原始告警处理状态"),
            @Param(name = "alertId", type = ApiParamType.STRING, desc = "正式告警ID")
    })
    public Object myDoService(JSONObject param) {
        List<JSONObject> rows = alertSelfCheckMapper.listOrigins(param.getString("testId"));
        if (rows.isEmpty()) {
            JSONObject result = new JSONObject();
            result.put("originStatus", "pending");
            return result;
        }
        if (rows.size() > 1) {
            throw new ApiRuntimeException("自检消息存在多条原始告警，无法唯一关联");
        }
        JSONObject row = rows.get(0);
        if (!AlertOriginStatus.SUCCEED.getValue().equals(row.getString("originStatus"))) {
            throw new ApiRuntimeException("原始告警 {0} 处理状态为 {1}，请查看原始告警详情", row.getString("originId"), row.getString("originStatus"));
        }
        return row;
    }
}
