package com.github.cocosoys.mc.custompanel.spring.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.github.cocosoys.mc.custompanel.spring.entity.PanelAction;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelEvent;
import com.github.cocosoys.mc.custompanel.spring.entity.PanelPage;
import com.github.cocosoys.mc.soyshttpovermc.orm.DATA;
import com.github.cocosoys.mc.soyshttpovermc.util.AjaxResult;

/**
 * 事件更新合并语义回归：解决「内联切动作后旧内联仍优先执行」「targetKey 清不掉」「部分更新误清绑定」。
 */
public class PanelEventUpdateMergeTest {

    private final PanelEventServiceImpl service = new PanelEventServiceImpl(null);

    @Test
    public void switchFromInlineToBoundActionClearsInlineFieldsAndAllowsPageLevelTarget() {
        PanelEvent current = inlineCurrent();
        PanelEvent patch = basePatch();
        patch.setActionId(9L);
        patch.setInlineType(null);
        patch.setInlineTarget(null);
        patch.setTargetKey(null);
        patch.setConditionJson(null);

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, 9L);
            AjaxResult r = service.update(1L, patch, null);

            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals("修改成功", r.getMsg());
            ArgumentCaptor<PanelEvent> captor = ArgumentCaptor.forClass(PanelEvent.class);
            data.verify(() -> DATA.updateById(captor.capture()), times(1));
            PanelEvent saved = captor.getValue();
            assertEquals(Long.valueOf(9L), saved.getActionId());
            assertNull(saved.getInlineType());
            assertNull(saved.getInlineTarget());
            assertNull(saved.getTargetKey());
            assertNull(saved.getConditionJson());
        }
    }

    @Test
    public void switchFromBoundActionToInlineClearsActionId() {
        PanelEvent current = actionCurrent();
        PanelEvent patch = basePatch();
        patch.setTrigger(PanelEvent.Trigger.ON_CHANGE);
        patch.setActionId(null);
        patch.setInlineType(PanelEvent.InlineType.HTTP);
        patch.setInlineTarget("POST https://example.com/hook");

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, null);
            AjaxResult r = service.update(1L, patch, null);

            assertEquals(AjaxResult.SUCCESS, r.getCode());
            ArgumentCaptor<PanelEvent> captor = ArgumentCaptor.forClass(PanelEvent.class);
            data.verify(() -> DATA.updateById(captor.capture()), times(1));
            PanelEvent saved = captor.getValue();
            assertNull(saved.getActionId());
            assertEquals(PanelEvent.InlineType.HTTP, saved.getInlineType());
            assertEquals("POST https://example.com/hook", saved.getInlineTarget());
            assertEquals(PanelEvent.Trigger.ON_CHANGE, saved.getTrigger());
        }
    }

    @Test
    public void partialPatchWithoutTriggerPreservesExistingBindings() {
        PanelEvent current = actionCurrent();
        current.setTargetKey("field_a");
        PanelEvent patch = new PanelEvent();
        patch.setEnabled("0");

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, 9L);
            AjaxResult r = service.update(1L, patch, null);

            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals(Long.valueOf(9L), current.getActionId());
            assertEquals("field_a", current.getTargetKey());
            assertEquals(PanelEvent.Trigger.ON_CLICK, current.getTrigger());
            assertEquals("0", current.getEnabled());
        }
    }

    @Test
    public void fullFormUnbindingBothRejectedWithoutMutatingStoredRecord() {
        PanelEvent current = actionCurrent();
        PanelEvent patch = basePatch();
        patch.setActionId(null);
        patch.setInlineType(null);
        patch.setInlineTarget(null);

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, 9L);
            AjaxResult r = service.update(1L, patch, null);

            assertEquals(AjaxResult.ERROR, r.getCode());
            assertEquals(Long.valueOf(9L), current.getActionId());
            data.verify(() -> DATA.updateById(any(PanelEvent.class)), never());
        }
    }

    @Test
    public void nonObjectConditionJsonRejectedAndObjectAccepted() {
        PanelEvent current = actionCurrent();
        PanelEvent bad = basePatch();
        bad.setActionId(9L);
        bad.setConditionJson("123");

        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, 9L);
            AjaxResult r = service.update(1L, bad, null);
            assertEquals(AjaxResult.ERROR, r.getCode());
            data.verify(() -> DATA.updateById(any(PanelEvent.class)), never());
        }

        PanelEvent good = basePatch();
        good.setActionId(9L);
        good.setConditionJson("{\"field\":\"amount\",\"op\":\">\",\"value\":0}");
        try (MockedStatic<DATA> data = mockStatic(DATA.class)) {
            stubCommon(data, current, 9L);
            AjaxResult r = service.update(1L, good, null);
            assertEquals(AjaxResult.SUCCESS, r.getCode());
            assertEquals("{\"field\":\"amount\",\"op\":\">\",\"value\":0}", current.getConditionJson());
        }
    }

    private static void stubCommon(MockedStatic<DATA> data, PanelEvent current, Long actionId) {
        data.when(() -> DATA.get(PanelEvent.class, 1L)).thenReturn(current);
        data.when(() -> DATA.get(PanelPage.class, 1L)).thenReturn(page(1L));
        if (actionId != null) {
            PanelAction a = new PanelAction();
            a.setActionId(actionId);
            a.setPageId(1L);
            data.when(() -> DATA.get(PanelAction.class, actionId)).thenReturn(a);
        }
    }

    private static PanelEvent inlineCurrent() {
        PanelEvent e = basePatch();
        e.setEventId(1L);
        e.setTrigger(PanelEvent.Trigger.ON_CHANGE);
        e.setTargetKey("field_old");
        e.setConditionJson("{\"old\":true}");
        e.setInlineType(PanelEvent.InlineType.HTTP);
        e.setInlineTarget("https://old.example.com/api");
        e.setActionId(null);
        return e;
    }

    private static PanelEvent actionCurrent() {
        PanelEvent e = basePatch();
        e.setEventId(1L);
        e.setActionId(9L);
        e.setInlineType(null);
        e.setInlineTarget(null);
        return e;
    }

    private static PanelEvent basePatch() {
        PanelEvent e = new PanelEvent();
        e.setPageId(1L);
        e.setName("测试事件");
        e.setTrigger(PanelEvent.Trigger.ON_CLICK);
        e.setPriority(0);
        e.setEnabled("1");
        return e;
    }

    private static PanelPage page(Long id) {
        PanelPage p = new PanelPage();
        p.setPageId(id);
        return p;
    }
}
