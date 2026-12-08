/*
 *
 * Copyright (C) 2025  TechSure Co., Ltd.  All Rights Reserved.
 * This file is part of the NeatLogic software.
 * Licensed under the NeatLogic Sustainable Use License (NSUL), Version 4.x – 2025.
 * You may use this file only in compliance with the License.
 * See the LICENSE file distributed with this work for the full license text.
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *
 */

package neatlogic.module.alert.elasticsearch;

import co.elastic.clients.elasticsearch._types.query_dsl.MultiMatchQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import neatlogic.framework.alert.dto.AlertTrashVo;
import neatlogic.module.alert.dao.mapper.AlertTrashMapper;
import org.junit.Assert;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Map;

public class ElasticsearchAlertTrashIndexTest {

    /** 验证扩展属性值形态变化时，索引文档仍保留原始 JSON。 */
    @Test
    public void retainsRawAttributes() {
        ElasticsearchAlertTrashIndex index = new ElasticsearchAlertTrashIndex();
        AlertTrashVo alert = new AlertTrashVo();
        JSONObject objectAttributes = JSON.parseObject("{\"processtaskId\":{\"Status\":\"完成\"}}");
        alert.setAttrObj(objectAttributes);
        Map<String, Object> objectDocument = index.makeupDocument(alert);

        JSONObject scalarAttributes = JSON.parseObject("{\"processtaskId\":\"123\",\"values\":[1,true,null]}");
        alert.setAttrObj(scalarAttributes);
        Map<String, Object> scalarDocument = index.makeupDocument(alert);

        Assert.assertSame(objectAttributes, objectDocument.get("attrObj"));
        Assert.assertSame(scalarAttributes, scalarDocument.get("attrObj"));
    }

    /** 验证关键字搜索仅覆盖固定字段，并保留多词匹配和宽容解析。 */
    @Test
    public void searchesFixedFieldsWithLenientKeywordMatching() {
        ElasticsearchAlertTrashIndex index = new ElasticsearchAlertTrashIndex();
        AlertTrashVo alert = new AlertTrashVo();
        alert.setKeyword("磁盘 空间");

        MultiMatchQuery keywordQuery = index.myBuildQuery(alert).bool().must().get(0).multiMatch();
        Map<String, Object> fixedFields = index.makeupDocument(alert);
        fixedFields.remove("attrObj");

        Assert.assertEquals(fixedFields.keySet(), new HashSet<>(keywordQuery.fields()));
        Assert.assertEquals("磁盘 空间", keywordQuery.query());
        Assert.assertEquals(Operator.And, keywordQuery.operator());
        Assert.assertEquals(Boolean.TRUE, keywordQuery.lenient());
    }

    /**
     * 验证数据库中不存在目标告警时，单条索引重建直接结束而不抛出空指针异常。
     */
    @Test
    public void missingAlertTrashDoesNotCreateDocument() throws Exception {
        ElasticsearchAlertTrashIndex alertTrashIndex = new ElasticsearchAlertTrashIndex();
        AlertTrashMapper alertTrashMapper = (AlertTrashMapper) Proxy.newProxyInstance(
                AlertTrashMapper.class.getClassLoader(),
                new Class<?>[]{AlertTrashMapper.class},
                (proxy, method, args) -> null
        );
        Field mapperField = ElasticsearchAlertTrashIndex.class.getDeclaredField("alertTrashMapper");
        mapperField.setAccessible(true);
        mapperField.set(alertTrashIndex, alertTrashMapper);

        alertTrashIndex.myCreateDocument(123L);
    }
}
