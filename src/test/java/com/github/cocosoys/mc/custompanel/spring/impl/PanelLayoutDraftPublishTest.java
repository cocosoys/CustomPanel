package com.github.cocosoys.mc.custompanel.spring.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelField;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelLayout;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelPage;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.LayoutVO;
import com.github.cocosoys.mc.custompanel.spring.entity.vo.PanelLayoutSaveRequest;
import com.github.cocosoys.mc.soyshttpovermc.orm.DATA;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;

/**
 * 布局草稿/发布闭环单测：保存草稿不覆盖画布、设计器读最新草稿、运行态只读已发布、
 * 一键发布当前画布原子替换 PUBLISHED、JSON 顶层类型严格校验（JsonReader.parseObject 空 Map 陷阱回归）。
 */
public class PanelLayoutDraftPublishTest {

    private final PanelLayoutServiceImpl service = new PanelLayoutServiceImpl(null);

    @Test
    public void designerDetailPrefersHighestDraftWhileDetailStaysPublished() {
        PanelLayout v1 = layout(11L, 1, PanelLayout.Status.PUBLISHED);
        PanelLayout v2 = layout(12L, 2, PanelLayout.Status.DRAFT);
        PanelLayout v3 = layout(13L, 3, PanelLayout.Status.DRAFT);

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Arrays.asList(v3, v1, v2));
            data.when(() -> DATA.select(PanelField.class)).thenReturn(Collections.<PanelField>emptyList());

            AjaxResult designer = service.designerDetail(1L);
            assertEquals(AjaxResult.SUCCESS, designer.getCode());
            LayoutVO dvo = (LayoutVO) designer.getData();
            assertEquals(Long.valueOf(13L), dvo.getLayoutId());
            assertEquals(Integer.valueOf(3), dvo.getVersion());
            assertEquals(PanelLayout.Status.DRAFT, dvo.getStatus());

            AjaxResult runtime = service.detail(1L);
            assertEquals(AjaxResult.SUCCESS, runtime.getCode());
            LayoutVO rvo = (LayoutVO) runtime.getData();
            assertEquals(Long.valueOf(11L), rvo.getLayoutId());
            assertEquals(Integer.valueOf(1), rvo.getVersion());
            assertEquals(PanelLayout.Status.PUBLISHED, rvo.getStatus());
        }
    }

    @Test
    public void designerDetailReturnsNullDataWhenPageHasNoLayout() {
        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Collections.<PanelLayout>emptyList());
            data.when(() -> DATA.select(PanelField.class)).thenReturn(Collections.<PanelField>emptyList());

            AjaxResult r = service.designerDetail(1L);
            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals(null, r.getData());
        }
    }

    @Test
    public void saveInsertsNewDraftAndReturnsLayoutVoWithMessage() {
        PanelLayout v1 = layout(11L, 1, PanelLayout.Status.PUBLISHED);
        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Collections.singletonList(v1));

            AjaxResult r = service.save(request(1L, "{\"gutter\":12}", "[{\"vModel\":\"a\"}]"), null);

            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals("草稿已保存（未发布）", r.getMsg());
            assertTrue(r.getData() instanceof LayoutVO);
            LayoutVO vo = (LayoutVO) r.getData();
            assertEquals(Integer.valueOf(2), vo.getVersion());
            assertEquals(PanelLayout.Status.DRAFT, vo.getStatus());

            ArgumentCaptor<PanelLayout> captor = ArgumentCaptor.forClass(PanelLayout.class);
            data.verify(() -> DATA.insert(captor.capture()), times(1));
            assertEquals(Integer.valueOf(2), captor.getValue().getVersion());
            assertEquals(PanelLayout.Status.DRAFT, captor.getValue().getStatus());
            assertEquals("{\"gutter\":12}", captor.getValue().getFormConfJson());
            data.verify(() -> DATA.updateById(any(PanelLayout.class)), never());
            // 原 PUBLISHED 记录未被改动
            assertEquals(PanelLayout.Status.PUBLISHED, v1.getStatus());
        }
    }

    @Test
    public void publishCurrentDemotesOldPublishedAndInsertsNewPublished() {
        PanelLayout v1 = layout(11L, 1, PanelLayout.Status.PUBLISHED);
        PanelLayout v2 = layout(12L, 2, PanelLayout.Status.DRAFT);
        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Arrays.asList(v1, v2));

            AjaxResult r = service.publishCurrent(request(1L, "{\"span\":24}", "[{\"vModel\":\"b\"}]"), null);

            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals("发布成功", r.getMsg());
            assertEquals(PanelLayout.Status.DRAFT, v1.getStatus());
            assertEquals(PanelLayout.Status.DRAFT, v2.getStatus());
            data.verify(() -> DATA.updateById(v1), times(1));
            data.verify(() -> DATA.updateById(v2), never());

            ArgumentCaptor<PanelLayout> captor = ArgumentCaptor.forClass(PanelLayout.class);
            data.verify(() -> DATA.insert(captor.capture()), times(1));
            PanelLayout inserted = captor.getValue();
            assertEquals(Integer.valueOf(3), inserted.getVersion());
            assertEquals(PanelLayout.Status.PUBLISHED, inserted.getStatus());
            assertEquals("[{\"vModel\":\"b\"}]", inserted.getFieldsJson());

            LayoutVO vo = (LayoutVO) r.getData();
            assertEquals(Integer.valueOf(3), vo.getVersion());
            assertEquals(PanelLayout.Status.PUBLISHED, vo.getStatus());
        }
    }

    @Test
    public void saveAndPublishCurrentRejectNonObjectFormConfAndNonArrayFields() {
        // 每个用例特意覆盖 JsonReader.parseObject / parseArray 静默返回空集合的陷阱值
        String[][] invalid = {
                {"123", "[{}]"},
                {"[]", "[{}]"},
                {"\"str\"", "[{}]"},
                {"{}", "{}"},
                {"{}", "\"not-array\""},
                {"{broken", "[{}]"},
                {"{}", "[broken"}
        };
        for (String[] pair : invalid) {
            PanelLayoutSaveRequest req = request(1L, pair[0], pair[1]);
            try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
                data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
                data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Collections.<PanelLayout>emptyList());

                AjaxResult s = service.save(req, null);
                assertEquals("save must reject " + pair[0] + " / " + pair[1],
                        AjaxResult.ERROR, s.getCode());
                AjaxResult p = service.publishCurrent(req, null);
                assertEquals("publishCurrent must reject " + pair[0] + " / " + pair[1],
                        AjaxResult.ERROR, p.getCode());
                data.verify(() -> DATA.insert(any(PanelLayout.class)), never());
            }
        }
    }

    @Test
    public void saveDefaultsNullJsonToEmptyObjectAndArray() {
        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            data.when(() -> DATA.select(PanelLayout.class)).thenReturn(Collections.<PanelLayout>emptyList());

            AjaxResult r = service.save(request(1L, null, null), null);
            assertEquals(AjaxResult.SUCCESS, r.getCode());
            ArgumentCaptor<PanelLayout> captor = ArgumentCaptor.forClass(PanelLayout.class);
            data.verify(() -> DATA.insert(captor.capture()), times(1));
            assertEquals("{}", captor.getValue().getFormConfJson());
            assertEquals("[]", captor.getValue().getFieldsJson());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void limitsContainsThresholdsAndOptions() {
        AjaxResult r = service.limits();
        assertEquals(AjaxResult.SUCCESS, r.getCode());
        Map<String, Object> data = (Map<String, Object>) r.getData();
        assertEquals(200, ((Number) data.get("maxFields")).intValue());
        assertEquals(262144, ((Number) data.get("maxConfBytes")).intValue());
        assertEquals(4096, ((Number) data.get("maxInlineTargetBytes")).intValue());

        List<Map<String, Object>> triggers = (List<Map<String, Object>>) data.get("triggers");
        assertEquals(5, triggers.size());
        List<Map<String, Object>> inlineTypes = (List<Map<String, Object>>) data.get("inlineTypes");
        assertEquals(2, inlineTypes.size());
        assertEquals("HTTP", inlineTypes.get(0).get("value"));
        assertEquals("INTERNAL", inlineTypes.get(1).get("value"));
    }

    @Test
    public void schemaFieldsFlattenLegacyContainersAndExcludeButtons() {
        com.github.cocosoys.mc.custompanel.spring.service.IPanelLayoutService ls =
                org.mockito.Mockito.mock(com.github.cocosoys.mc.custompanel.spring.service.IPanelLayoutService.class);
        PanelLayout l = layout(11L, 1, PanelLayout.Status.PUBLISHED);
        l.setFieldsJson("["
                + "{\"tag\":\"rowFormItem\",\"children\":["
                + "{\"tag\":\"el-input\",\"vModel\":\"innerName\",\"label\":\"内部名\",\"showInList\":true},"
                + "{\"tag\":\"el-button\",\"vModel\":\"btn_1\",\"label\":\"按钮\"}]} ,"
                + "{\"tag\":\"el-button\",\"vModel\":\"btn_2\",\"label\":\"顶层按钮\"},"
                + "{\"tag\":\"el-input\",\"vModel\":\"topField\",\"label\":\"顶层字段\",\"showInList\":true}"
                + "]");
        org.mockito.Mockito.when(ls.latestPublished(1L)).thenReturn(l);
        PanelPageServiceImpl pageService = new PanelPageServiceImpl(null, null, ls, null, null);

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
            com.github.cocosoys.mc.custompanel.spring.entity.vo.PageSchemaVO vo =
                    (com.github.cocosoys.mc.custompanel.spring.entity.vo.PageSchemaVO) pageService.schema(1L).getData();
            assertEquals(2, vo.getFields().size());
            java.util.Set<String> keys = new java.util.HashSet<>();
            for (com.github.cocosoys.mc.custompanel.spring.entity.vo.FieldDefVO f : vo.getFields()) {
                keys.add(f.getFieldKey());
            }
            assertTrue(keys.contains("innerName"));
            assertTrue(keys.contains("topField"));
        }
    }

    private static PanelPage page(Long id) {
        PanelPage p = new PanelPage();
        p.setPageId(id);
        return p;
    }

    private static PanelLayout layout(Long id, int version, String status) {
        PanelLayout l = new PanelLayout();
        l.setLayoutId(id);
        l.setPageId(1L);
        l.setVersion(version);
        l.setStatus(status);
        l.setFormConfJson("{}");
        l.setFieldsJson("[]");
        return l;
    }

    private static PanelLayoutSaveRequest request(Long pageId, String formConfJson, String fieldsJson) {
        PanelLayoutSaveRequest r = new PanelLayoutSaveRequest();
        r.setPageId(pageId);
        r.setFormConfJson(formConfJson);
        r.setFieldsJson(fieldsJson);
        return r;
    }
}
