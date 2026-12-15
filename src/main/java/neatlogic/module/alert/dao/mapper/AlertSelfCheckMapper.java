package neatlogic.module.alert.dao.mapper;

import com.alibaba.fastjson.JSONObject;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 自检仅投影关联标识和状态，避免读取压缩报文及插件敏感配置。 */
public interface AlertSelfCheckMapper {
    /** 根据订阅标识和随机串定位原始告警及对应正式记录。 */
    List<JSONObject> listOrigins(String testId);

    /** 查询当前告警的指定配置实例，包含子插件及尚未执行的配置。 */
    List<JSONObject> listAudits(@Param("alertId") Long alertId, @Param("ids") List<Long> ids);

    /** 按展示文本检索事件插件，或按配置 ID 列表回显已选项。 */
    List<JSONObject> listHandlers(@Param("typeName") String typeName, @Param("keyword") String keyword,
                                  @Param("ids") List<Long> ids);
}
