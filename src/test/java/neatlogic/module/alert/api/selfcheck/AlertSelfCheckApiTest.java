package neatlogic.module.alert.api.selfcheck;

import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.dto.AlertTypeVo;
import neatlogic.framework.exception.core.ApiRuntimeException;
import neatlogic.framework.mq.core.IMqHandler;
import neatlogic.framework.mq.core.MqHandlerFactory;
import neatlogic.framework.mq.dao.mapper.MqSubscribeMapper;
import neatlogic.framework.mq.dao.mapper.MqTopicMapper;
import neatlogic.framework.mq.dto.MqSendResultVo;
import neatlogic.framework.mq.dto.SubscribeVo;
import neatlogic.framework.mq.dto.TopicVo;
import neatlogic.framework.selfcheck.annotation.SelfCheckApi;
import neatlogic.framework.selfcheck.core.SelfCheckContextHolder;
import neatlogic.framework.selfcheck.dto.SelfCheckContextVo;
import neatlogic.module.alert.dao.mapper.AlertSelfCheckMapper;
import neatlogic.module.alert.dao.mapper.AlertTypeMapper;
import neatlogic.module.alert.mq.AlertSelfCheckMarker;
import neatlogic.module.alert.mq.AlertSubscribe;
import org.junit.Assert;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.*;

/** 使用内存替身验证生产规则自检，不连接数据库和真实消息队列。 */
public class AlertSelfCheckApiTest {
    /** 模拟目标订阅和消息代理，仅允许一次带回执投递，并验证同主题订阅互相隔离。 */
    @Test
    @SuppressWarnings("unchecked")
    public void sendOnceAndMatchOnlyTargetSubscription() throws Exception {
        SendSelfCheckAlertApi api = new SendSelfCheckAlertApi();
        SubscribeVo sub = new SubscribeVo();
        sub.setId(17L);
        sub.setClassName(AlertSubscribe.class.getName());
        sub.setHandler("selfcheck-test");
        sub.setIsActive(1);
        sub.setConfig(JSONObject.parseObject("{\"adaptor\":\"demo\",\"alertType\":\"demo\"}"));
        sub.setTopicName("test");
        AlertTypeVo type = new AlertTypeVo();
        type.setIsActive(1);
        TopicVo topic = new TopicVo();
        topic.setName("test");
        topic.setIsActive(1);
        topic.setHandler(sub.getHandler());
        inject(api, MqSubscribeMapper.class, "getSubscribeById", sub);
        inject(api, MqTopicMapper.class, "getTopicByName", topic);
        inject(api, AlertTypeMapper.class, "getAlertTypeByName", type);
        List<String> sent = new ArrayList<>();
        IMqHandler handler = (IMqHandler) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IMqHandler.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "isEnable":
                            return true;
                        case "getName":
                            return sub.getHandler();
                        case "sendWithResult":
                            Assert.assertEquals("test", args[0]);
                            sent.add((String) args[1]);
                            return new MqSendResultVo();
                        default:
                            throw new AssertionError(method.getName());
                    }
                });
        Field field = MqHandlerFactory.class.getDeclaredField("componentMap");
        field.setAccessible(true);
        Map<String, IMqHandler> handlers = (Map<String, IMqHandler>) field.get(null);
        Assert.assertNull(handlers.putIfAbsent(sub.getHandler(), handler));
        try {
            SelfCheckContextHolder.set(new SelfCheckContextVo());
            JSONObject param = new JSONObject();
            param.put("subscribeId", sub.getId());
            param.put("content", "payload=${testId}");
            JSONObject result = (JSONObject) api.myDoService(param);
            String id = result.getString("testId");
            Assert.assertEquals(Collections.singletonList("payload=" + id), sent);
            Assert.assertEquals(id, AlertSelfCheckMarker.extract(17L, sent.get(0)));
            Assert.assertNull(AlertSelfCheckMarker.extract(18L, sent.get(0)));
            Assert.assertNull(AlertSelfCheckMarker.extract(17L, "ordinary"));
        } finally {
            SelfCheckContextHolder.clear();
            handlers.remove(sub.getHandler());
        }
    }

    /** 禁止绕开自检执行上下文直接调用发送接口。 */
    @Test(expected = ApiRuntimeException.class)
    public void rejectDirectInvocation() throws Exception {
        new SendSelfCheckAlertApi().myDoService(new JSONObject());
    }

    /** 不将仅接收但未保存的告警判定为正式告警。 */
    @Test
    public void waitForSavedAlert() throws Exception {
        GetSelfCheckAlertApi api = new GetSelfCheckAlertApi();
        List<JSONObject> rows = new ArrayList<>();
        inject(api, AlertSelfCheckMapper.class, "listOrigins", rows);
        JSONObject param = new JSONObject();
        param.put("testId", AlertSelfCheckMarker.create(17L));
        Assert.assertEquals("pending", ((JSONObject) api.myDoService(param)).getString("originStatus"));
        JSONObject row = new JSONObject();
        rows.add(row);
        row.put("originStatus", "succeed");
        Assert.assertNull(((JSONObject) api.myDoService(param)).get("alertId"));
        row.put("alertId", "9007199254740993");
        Assert.assertEquals("9007199254740993", ((JSONObject) api.myDoService(param)).getString("alertId"));
    }

    /** 已选插件必须全部成功，不应由另一条成功的审计掩盖失败记录。 */
    @Test
    public void allSelectedEventsMustSucceed() throws Exception {
        GetSelfCheckAlertEventsApi api = new GetSelfCheckAlertEventsApi();
        JSONObject first = JSONObject.parseObject("{\"eventHandlerId\":\"1\",\"status\":\"succeed\"}");
        JSONObject second = JSONObject.parseObject("{\"eventHandlerId\":\"2\"}");
        List<JSONObject> rows = new ArrayList<>(Arrays.asList(first, second));
        inject(api, AlertSelfCheckMapper.class, "listAudits", rows);
        JSONObject param = JSONObject.parseObject("{\"alertId\":99,\"eventHandlerIdList\":[1,\"2\"]}");
        String stopField = api.getClass().getAnnotation(SelfCheckApi.class).stopPollingField();
        for (String status : Arrays.asList("failed", "pending", "skipped", "disabled", "suppress", "breaked", "running", "succeed")) {
            second.put("status", status);
            JSONObject response = (JSONObject) api.myDoService(param);
            Assert.assertEquals("succeed".equals(status), response.getBooleanValue("passed"));
            Assert.assertEquals(!Arrays.asList("succeed", "pending", "running").contains(status), response.get(stopField));
        }
        rows.add(JSONObject.parseObject("{\"eventHandlerId\":\"2\",\"status\":\"failed\"}"));
        first.put("status", "running");
        JSONObject mixed = (JSONObject) api.myDoService(param);
        Assert.assertFalse(mixed.getBooleanValue("passed"));
        Assert.assertTrue(mixed.getBooleanValue("terminalFailure"));
        Assert.assertEquals(3, mixed.getJSONArray("eventList").size());
    }

    /** 在测试内装配仅允许指定读操作的 Mapper。 */
    private void inject(Object api, Class<?> type, String methodName, Object value) throws Exception {
        String name = type.getSimpleName();
        Field field = api.getClass().getDeclaredField(Character.toLowerCase(name.charAt(0)) + name.substring(1));
        field.setAccessible(true);
        field.set(api, Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            Assert.assertEquals(methodName, method.getName());
            return value;
        }));
    }
}
